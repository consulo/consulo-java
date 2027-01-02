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

import com.intellij.java.impl.codeInsight.CodeInsightUtil;
import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.progress.ProgressIndicatorProvider;
import consulo.document.util.TextRange;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.ElementIntentionTool;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.util.lang.ref.Ref;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * @author Danila Ponomarenko
 */
@ExtensionImpl
public class ReplaceCastWithVariableAction extends ElementIntentionTool {

  @Override
  public String getId() {
    return "java.ReplaceCastWithVariableAction";
  }

  @Override
  public Language getLanguage() {
    return JavaLanguage.INSTANCE;
  }

  @Override
  public LocalizeValue[] getGroupPath() {
    return new LocalizeValue[]{JavaIntentionLocalize.groupOther()};
  }

  @Override
  public LocalizeValue getDescription() {
    return JavaIntentionLocalize.replaceCastWithVariableDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      JavaFileType.INSTANCE,
      JavaIntentionLocalize.replaceCastWithVariableBefore(),
      JavaIntentionLocalize.replaceCastWithVariableAfter()
    ));
  }

  @Override
  public LocalizeValue getName() {
    return CodeInsightLocalize.intentionReplaceCastWithVarFamily();
  }

  @Override
  @RequiredReadAction
  protected @Nullable LocalizeValue getFixName(IntentionContext context, PsiElement element) {
    PsiTypeCastExpression typeCastExpression = PsiTreeUtil.getParentOfType(element, PsiTypeCastExpression.class);
    PsiLocalVariable replacement = typeCastExpression == null ? null : findReplacement(typeCastExpression);
    return replacement == null
      ? null
      : CodeInsightLocalize.intentionReplaceCastWithVarText(typeCastExpression.getText(), replacement.getName());
  }

  @Override
  @RequiredReadAction
  protected void applyFix(IntentionContext context, PsiElement element) {
    PsiTypeCastExpression typeCastExpression = PsiTreeUtil.getParentOfType(element, PsiTypeCastExpression.class);
    PsiLocalVariable replacement = typeCastExpression == null ? null : findReplacement(typeCastExpression);
    if (replacement == null) {
      return;
    }

    PsiElement toReplace = typeCastExpression.getParent() instanceof PsiParenthesizedExpression parenthesizedExpression
      ? parenthesizedExpression : typeCastExpression;
    PsiElementFactory factory = JavaPsiFacade.getElementFactory(context.project());
    toReplace.replace(factory.createExpressionFromText(replacement.getName(), toReplace));
  }

  @RequiredReadAction
  private static @Nullable PsiLocalVariable findReplacement(PsiTypeCastExpression typeCastExpression) {
    PsiMethod method = PsiTreeUtil.getParentOfType(typeCastExpression, PsiMethod.class);
    if (method == null || !(typeCastExpression.getOperand() instanceof PsiReferenceExpression operandReference)) {
      return null;
    }
    PsiElement resolved = operandReference.resolve();
    return resolved instanceof PsiParameter || resolved instanceof PsiLocalVariable
      ? findReplacement(method, (PsiVariable)resolved, typeCastExpression)
      : null;
  }

  @Nullable
  @RequiredReadAction
  private static PsiLocalVariable findReplacement(
    PsiMethod method,
    PsiVariable castedVar,
    PsiTypeCastExpression expression
  ) {
    TextRange expressionTextRange = expression.getTextRange();
    for (PsiExpression occurrence : CodeInsightUtil.findExpressionOccurrences(method,expression)){
      ProgressIndicatorProvider.checkCanceled();
      TextRange occurrenceTextRange = occurrence.getTextRange();
      if (occurrence == expression || occurrenceTextRange.getEndOffset() >= expressionTextRange.getStartOffset()) {
        continue;
      }

      PsiLocalVariable variable = getVariable(occurrence);

      PsiCodeBlock methodBody = method.getBody();
      if (variable != null && methodBody != null &&
          !isChangedBetween(castedVar, methodBody, occurrence, expression) && !isChangedBetween(variable, methodBody, occurrence, expression)) {
        return variable;
      }
    }


    return null;
  }

  private static boolean isChangedBetween(
    final PsiVariable variable,
    PsiElement scope,
    final PsiElement start,
    final PsiElement end
  ) {
    if (variable.hasModifierProperty(PsiModifier.FINAL)) {
      return false;
    }

    final Ref<Boolean> result = new Ref<>();

    scope.accept(
      new JavaRecursiveElementWalkingVisitor() {
        private boolean inScope = false;

        @Override
        public void visitElement(PsiElement element) {
          if (element == start) {
            inScope = true;
          }
          if (element == end) {
            inScope = false;
            stopWalking();
          }
          super.visitElement(element);
        }

        @Override
        public void visitAssignmentExpression(PsiAssignmentExpression expression) {
          if (inScope && expression.getLExpression() instanceof PsiReferenceExpression referenceExpression) {
            if (variable.equals(referenceExpression.resolve())) {
              result.set(true);
              stopWalking();
            }
          }
          super.visitAssignmentExpression(expression);
        }
      }
    );
    return result.get() == Boolean.TRUE;
  }

  @Nullable
  private static PsiLocalVariable getVariable(PsiExpression occurrence) {
    PsiElement parent = occurrence.getParent();

    if (parent instanceof PsiLocalVariable localVariable) {
      return localVariable;
    }

    if (parent instanceof PsiAssignmentExpression assignmentExpression) {
      if (assignmentExpression.getLExpression() instanceof PsiReferenceExpression) {
        PsiReferenceExpression referenceExpression = (PsiReferenceExpression)assignmentExpression.getLExpression();
        PsiElement resolved = referenceExpression.resolve();
        if (resolved instanceof PsiLocalVariable localVariable) {
          return localVariable;
        }
      }
    }

    return null;
  }
}
