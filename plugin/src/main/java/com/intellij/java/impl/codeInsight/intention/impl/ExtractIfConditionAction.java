/*
 * Copyright 2000-2012 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.intellij.java.impl.codeInsight.intention.impl;

import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiExpressionTrimRenderer;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.document.util.TextRange;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.ast.IElementType;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.intention.ElementIntentionTool;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * @author Danila Ponomarenko
 */
@ExtensionImpl
public class ExtractIfConditionAction extends ElementIntentionTool {
  @Override
  public String getId() {
    return "java.ExtractIfConditionAction";
  }

  @Override
  public Language getLanguage() {
    return JavaLanguage.INSTANCE;
  }

  @Override
  public LocalizeValue[] getGroupPath() {
    return new LocalizeValue[]{JavaIntentionLocalize.groupControlFlow()};
  }

  @Override
  public LocalizeValue getDescription() {
    return JavaIntentionLocalize.extractIfConditionDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      JavaFileType.INSTANCE,
      JavaIntentionLocalize.extractIfConditionBefore(),
      JavaIntentionLocalize.extractIfConditionAfter()
    ));
  }

  @Override
  public LocalizeValue getName() {
    return CodeInsightLocalize.intentionExtractIfConditionFamily();
  }

  @Override
  @RequiredReadAction
  protected @Nullable LocalizeValue getFixName(IntentionContext context, PsiElement element) {
    PsiIfStatement ifStatement = PsiTreeUtil.getParentOfType(element, PsiIfStatement.class);
    if (ifStatement == null || ifStatement.getCondition() == null) {
      return null;
    }

    PsiExpression condition = ifStatement.getCondition();

    if (condition == null || !(condition instanceof PsiPolyadicExpression)) {
      return null;
    }

    PsiPolyadicExpression polyadicExpression = (PsiPolyadicExpression)condition;
    PsiType expressionType = polyadicExpression.getType();
    if (expressionType == null || !PsiType.BOOLEAN.isAssignableFrom(expressionType)) {
      return null;
    }

    IElementType operation = polyadicExpression.getOperationTokenType();

    if (operation != JavaTokenType.OROR && operation != JavaTokenType.ANDAND) {
      return null;
    }

    PsiExpression operand = findOperand(element, polyadicExpression);

    if (operand == null) {
      return null;
    }
    return CodeInsightLocalize.intentionExtractIfConditionText(PsiExpressionTrimRenderer.render(operand));
  }

  @Override
  @RequiredReadAction
  protected void applyFix(IntentionContext context, PsiElement element) {
    Project project = context.project();
    PsiIfStatement ifStatement = PsiTreeUtil.getParentOfType(element, PsiIfStatement.class);
    if (ifStatement == null) {
      return;
    }

    PsiElementFactory factory = JavaPsiFacade.getInstance(project).getElementFactory();
    CodeStyleManager codeStyleManager = CodeStyleManager.getInstance(project);

    PsiStatement newIfStatement = create(factory, ifStatement, element);
    if (newIfStatement == null) {
      return;
    }

    ifStatement.replace(codeStyleManager.reformat(newIfStatement));
  }

  @Nullable
  @RequiredReadAction
  private static PsiStatement create(PsiElementFactory factory, PsiIfStatement ifStatement, PsiElement element) {
    PsiExpression condition = ifStatement.getCondition();

    if (condition == null || !(condition instanceof PsiPolyadicExpression)) {
      return null;
    }

    PsiPolyadicExpression polyadicExpression = (PsiPolyadicExpression)condition;

    PsiExpression operand = findOperand(element, polyadicExpression);

    if (operand == null) {
      return null;
    }

    return create(
      factory,
      ifStatement.getThenBranch(), ifStatement.getElseBranch(),
      operand,
      removeOperand(factory, polyadicExpression, operand),
      polyadicExpression.getOperationTokenType()
    );
  }

  @RequiredReadAction
  private static PsiExpression removeOperand(
    PsiElementFactory factory,
    PsiPolyadicExpression expression,
    PsiExpression operand
  ) {
    StringBuilder sb = new StringBuilder();
    for (PsiExpression e : expression.getOperands()) {
      if (e == operand) continue;
      PsiJavaToken token = expression.getTokenBeforeOperand(e);
      if (token != null && sb.length() != 0) {
        sb.append(token.getText()).append(" ");
      }
      sb.append(e.getText());
    }
    return factory.createExpressionFromText(sb.toString(), expression);
  }

  @Nullable
  @RequiredReadAction
  private static PsiStatement create(
    PsiElementFactory factory,
    @Nullable PsiStatement thenBranch,
    @Nullable PsiStatement elseBranch,
    PsiExpression extract,
    PsiExpression leave,
    IElementType operation
  ) {
    if (thenBranch == null) {
      return null;
    }

    if (operation == JavaTokenType.OROR) {
      return createOrOr(factory, thenBranch, elseBranch, extract, leave);
    }
    if (operation == JavaTokenType.ANDAND) {
      return createAndAnd(factory, thenBranch, elseBranch, extract, leave);
    }

    return null;
  }

  @RequiredReadAction
  private static PsiStatement createAndAnd(
    PsiElementFactory factory,
    PsiStatement thenBranch,
    @Nullable PsiStatement elseBranch,
    PsiExpression extract,
    PsiExpression leave
  ) {
    return factory.createStatementFromText(
      createIfString(extract, createIfString(leave, thenBranch, elseBranch), elseBranch),
      thenBranch
    );
  }

  @RequiredReadAction
  private static PsiStatement createOrOr(
    PsiElementFactory factory,
    PsiStatement thenBranch,
    @Nullable PsiStatement elseBranch,
    PsiExpression extract,
    PsiExpression leave
  ) {
    return factory.createStatementFromText(
      createIfString(extract, thenBranch, createIfString(leave, thenBranch, elseBranch)),
      thenBranch
    );
  }

  @RequiredReadAction
  private static String createIfString(
    PsiExpression condition,
    PsiStatement thenBranch,
    @Nullable PsiStatement elseBranch
  ) {
    return createIfString(condition.getText(), toThenBranchString(thenBranch), toElseBranchString(elseBranch));
  }

  @RequiredReadAction
  private static String createIfString(PsiExpression condition, PsiStatement thenBranch, @Nullable String elseBranch) {
    return createIfString(condition.getText(), toThenBranchString(thenBranch), elseBranch);
  }

  @RequiredReadAction
  private static String createIfString(PsiExpression condition, String thenBranch, @Nullable PsiStatement elseBranch) {
    return createIfString(condition.getText(), thenBranch, toElseBranchString(elseBranch));
  }

  private static String createIfString(String condition, String thenBranch, @Nullable String elseBranch) {
    String elsePart = elseBranch != null ? " else " + elseBranch : "";
    return "if (" + condition + ")\n" + thenBranch + elsePart;
  }

  @RequiredReadAction
  private static String toThenBranchString(PsiStatement statement) {
    return statement instanceof PsiBlockStatement ? statement.getText() : "{ " + statement.getText() + " }";
  }

  @Nullable
  @RequiredReadAction
  private static String toElseBranchString(@Nullable PsiStatement statement) {
    if (statement == null) {
      return null;
    }

    return statement instanceof PsiBlockStatement || statement instanceof PsiIfStatement
      ? statement.getText() : "{ " + statement.getText() + " }";
  }

  @Nullable
  @RequiredReadAction
  private static PsiExpression findOperand(PsiElement e, PsiPolyadicExpression expression) {
    TextRange elementTextRange = e.getTextRange();

    for (PsiExpression operand : expression.getOperands()) {
      TextRange operandTextRange = operand.getTextRange();
      if (operandTextRange != null && operandTextRange.contains(elementTextRange)) {
        return operand;
      }
    }
    return null;
  }
}
