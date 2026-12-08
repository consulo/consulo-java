/*
 * Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 */
package com.siyeh.ig;

import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.util.TypeConversionUtil;
import com.siyeh.ig.psiutils.CommentTracker;
import com.intellij.java.analysis.codeInspection.ParenthesesUtils;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.psi.PsiElement;
import consulo.project.Project;

import org.jspecify.annotations.Nullable;

public class PsiReplacementUtil {

  /**
   * Consider to use {@link #replaceExpression(PsiExpression, String, CommentTracker)} to preserve comments
   */
  public static void replaceExpression(PsiExpression expression, String newExpressionText) {
    Project project = expression.getProject();
    JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(project);
    PsiElementFactory factory = psiFacade.getElementFactory();
    PsiExpression newExpression = factory.createExpressionFromText(newExpressionText, expression);
    PsiElement replacementExpression = expression.replace(newExpression);
    CodeStyleManager styleManager = CodeStyleManager.getInstance(project);
    styleManager.reformat(replacementExpression);
  }

  /**
   * @param tracker ensure to {@link CommentTracker#markUnchanged(PsiElement)} expressions used as getText in newExpressionText
   */
  public static void replaceExpression(PsiExpression expression, String newExpressionText, CommentTracker tracker) {
    Project project = expression.getProject();
    PsiElement replacementExpression = tracker.replaceAndRestoreComments(expression, newExpressionText);
    CodeStyleManager.getInstance(project).reformat(replacementExpression);
  }

  public static PsiElement replaceExpressionAndShorten(PsiExpression expression, String newExpressionText) {
    Project project = expression.getProject();
    JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(project);
    PsiElementFactory factory = psiFacade.getElementFactory();
    PsiExpression newExpression = factory.createExpressionFromText(newExpressionText, expression);
    PsiElement replacementExp = expression.replace(newExpression);
    JavaCodeStyleManager javaCodeStyleManager = JavaCodeStyleManager.getInstance(project);
    javaCodeStyleManager.shortenClassReferences(replacementExp);
    CodeStyleManager styleManager = CodeStyleManager.getInstance(project);
    return styleManager.reformat(replacementExp);
  }

  public static PsiElement replaceExpressionAndShorten(PsiExpression expression, String newExpressionText, CommentTracker tracker) {
    Project project = expression.getProject();
    PsiElement replacementExp = tracker.replaceAndRestoreComments(expression, newExpressionText);
    JavaCodeStyleManager javaCodeStyleManager = JavaCodeStyleManager.getInstance(project);
    javaCodeStyleManager.shortenClassReferences(replacementExp);
    CodeStyleManager styleManager = CodeStyleManager.getInstance(project);
    return styleManager.reformat(replacementExp);
  }

  /**
   * Consider to use {@link #replaceStatement(PsiStatement, String, CommentTracker)} to preserve comments
   */
  public static PsiElement replaceStatement(PsiStatement statement, String newStatementText) {
    Project project = statement.getProject();
    JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(project);
    PsiElementFactory factory = psiFacade.getElementFactory();
    PsiStatement newStatement = factory.createStatementFromText(newStatementText, statement);
    PsiElement replacementExp = statement.replace(newStatement);
    CodeStyleManager styleManager = CodeStyleManager.getInstance(project);
    return styleManager.reformat(replacementExp);
  }

  /**
   * @param commentTracker ensure to {@link CommentTracker#markUnchanged(PsiElement)} expressions used as getText in newStatementText
   */
  public static PsiElement replaceStatement(PsiStatement statement, String newStatementText, CommentTracker commentTracker) {
    Project project = statement.getProject();
    PsiElement replacementExp = commentTracker.replaceAndRestoreComments(statement, newStatementText);
    CodeStyleManager styleManager = CodeStyleManager.getInstance(project);
    return styleManager.reformat(replacementExp);
  }

  /**
   * Consider to use {@link #replaceStatementAndShortenClassNames(PsiStatement, String, CommentTracker)} to preserve comments
   */
  public static void replaceStatementAndShortenClassNames(PsiStatement statement, String newStatementText) {
    replaceStatementAndShortenClassNames(statement, newStatementText, null);
  }

  /**
   * @param tracker ensure to {@link CommentTracker#markUnchanged(PsiElement)} expressions used as getText in newStatementText
   */
  public static PsiElement replaceStatementAndShortenClassNames(PsiStatement statement,
                                                                String newStatementText,
                                                                @Nullable CommentTracker tracker) {
    Project project = statement.getProject();
    CodeStyleManager styleManager = CodeStyleManager.getInstance(project);
    JavaCodeStyleManager javaStyleManager = JavaCodeStyleManager.getInstance(project);

    PsiStatement newStatement;
    if (tracker != null) {
      newStatement = (PsiStatement) tracker.replaceAndRestoreComments(statement, newStatementText);
    } else {
      PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
      newStatement = (PsiStatement) statement.replace(factory.createStatementFromText(newStatementText, statement));
    }
    return styleManager.reformat(javaStyleManager.shortenClassReferences(newStatement));
  }

  public static void replaceExpressionWithReferenceTo(PsiExpression expression, PsiMember target) {
    Project project = expression.getProject();
    JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(project);
    PsiElementFactory factory = psiFacade.getElementFactory();
    PsiReferenceExpression newExpression = (PsiReferenceExpression) factory.createExpressionFromText("xxx", expression);
    CommentTracker tracker = new CommentTracker();
    PsiReferenceExpression replacementExpression = (PsiReferenceExpression) tracker.replaceAndRestoreComments(expression, newExpression);
    PsiElement element = replacementExpression.bindToElement(target);
    JavaCodeStyleManager styleManager = JavaCodeStyleManager.getInstance(project);
    styleManager.shortenClassReferences(element);
  }

  public static String getElementText(PsiElement element, @Nullable PsiElement elementToReplace, @Nullable String replacement) {
    StringBuilder out = new StringBuilder();
    getElementText(element, elementToReplace, replacement, out);
    return out.toString();
  }

  private static void getElementText(PsiElement element, @Nullable PsiElement elementToReplace,
                                     @Nullable String replacement, StringBuilder out) {
    if (element.equals(elementToReplace)) {
      out.append(replacement);
      return;
    }
    PsiElement[] children = element.getChildren();
    if (children.length == 0) {
      out.append(element.getText());
      return;
    }
    for (PsiElement child : children) {
      getElementText(child, elementToReplace, replacement, out);
    }
  }

  public static void replaceOperatorAssignmentWithAssignmentExpression(PsiAssignmentExpression assignmentExpression) {
    CommentTracker tracker = new CommentTracker();
    PsiJavaToken sign = assignmentExpression.getOperationSign();
    PsiExpression lhs = assignmentExpression.getLExpression();
    PsiExpression rhs = assignmentExpression.getRExpression();
    String operator = sign.getText();
    String newOperator = operator.substring(0, operator.length() - 1);
    String lhsText = tracker.text(lhs);
    String rhsText = (rhs == null) ? "" : tracker.text(rhs);
    boolean parentheses = ParenthesesUtils.areParenthesesNeeded(sign, rhs);
    String cast = getCastString(lhs, rhs);
    StringBuilder newExpression = new StringBuilder(lhsText);
    newExpression.append('=').append(cast);
    if (!cast.isEmpty()) {
      newExpression.append('(');
    }
    newExpression.append(lhsText).append(newOperator);
    if (parentheses) {
      newExpression.append('(').append(rhsText).append(')');
    } else {
      newExpression.append(rhsText);
    }
    if (!cast.isEmpty()) {
      newExpression.append(')');
    }
    replaceExpression(assignmentExpression, newExpression.toString(), tracker);
  }

  private static String getCastString(PsiExpression lhs, PsiExpression rhs) {
    if (lhs == null || rhs == null) {
      return "";
    }
    PsiType lType = lhs.getType();
    PsiType rType = rhs.getType();
    if (TypeConversionUtil.isNumericType(rType)) {
      rType = TypeConversionUtil.binaryNumericPromotion(lType, rType);
    }
    if (lType == null || rType == null ||
        TypeConversionUtil.isAssignable(lType, rType) || !TypeConversionUtil.areTypesConvertible(lType, rType)) {
      return "";
    }
    return '(' + lType.getCanonicalText() + ')';
  }
}
