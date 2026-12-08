/*
 * Copyright 2008-2010 Dave Griffith, Bas Leijdekkers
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
package com.siyeh.ig.psiutils;

import com.intellij.java.language.psi.*;
import consulo.language.ast.IElementType;
import consulo.language.psi.PsiElement;


class VariableValueUsedVisitor extends JavaRecursiveElementVisitor {

  private final PsiVariable variable;
  private boolean read = false;
  private boolean written = false;

  VariableValueUsedVisitor(PsiVariable variable) {
    this.variable = variable;
  }

  @Override
  public void visitElement(PsiElement element) {
    if (read || written) {
      return;
    }
    super.visitElement(element);
  }

  @Override
  public void visitAssignmentExpression(
      PsiAssignmentExpression assignment) {
    if (read || written) {
      return;
    }
    super.visitAssignmentExpression(assignment);
    PsiExpression lhs = assignment.getLExpression();
    if (lhs instanceof PsiReferenceExpression) {
      PsiReferenceExpression referenceExpression =
          (PsiReferenceExpression) lhs;
      PsiElement target = referenceExpression.resolve();
      if (variable.equals(target)) {
        written = true;
        return;
      }
    }
    PsiExpression rhs = assignment.getRExpression();
    if (rhs == null) {
      return;
    }
    VariableUsedVisitor visitor =
        new VariableUsedVisitor(variable);
    rhs.accept(visitor);
    read = visitor.isUsed();
  }

  @Override
  public void visitPrefixExpression(
      PsiPrefixExpression prefixExpression) {
    if (read || written) {
      return;
    }
    super.visitPrefixExpression(prefixExpression);
    IElementType tokenType = prefixExpression.getOperationTokenType();
    if (!tokenType.equals(JavaTokenType.PLUSPLUS) &&
        !tokenType.equals(JavaTokenType.MINUSMINUS)) {
      return;
    }
    PsiExpression operand = prefixExpression.getOperand();
    if (!(operand instanceof PsiReferenceExpression)) {
      return;
    }
    PsiReferenceExpression referenceExpression =
        (PsiReferenceExpression) operand;
    PsiElement target = referenceExpression.resolve();
    if (!variable.equals(target)) {
      return;
    }
    written = true;
  }

  @Override
  public void visitPostfixExpression(
      PsiPostfixExpression postfixExpression) {
    if (read || written) {
      return;
    }
    super.visitPostfixExpression(postfixExpression);
    IElementType tokenType = postfixExpression.getOperationTokenType();
    if (!tokenType.equals(JavaTokenType.PLUSPLUS) &&
        !tokenType.equals(JavaTokenType.MINUSMINUS)) {
      return;
    }
    PsiExpression operand = postfixExpression.getOperand();
    if (!(operand instanceof PsiReferenceExpression)) {
      return;
    }
    PsiReferenceExpression referenceExpression =
        (PsiReferenceExpression) operand;
    PsiElement target = referenceExpression.resolve();
    if (!variable.equals(target)) {
      return;
    }
    written = true;
  }

  @Override
  public void visitVariable(PsiVariable variable) {
    if (read || written) {
      return;
    }
    super.visitVariable(variable);
    PsiExpression initalizer = variable.getInitializer();
    if (initalizer == null) {
      return;
    }
    VariableUsedVisitor visitor =
        new VariableUsedVisitor(variable);
    initalizer.accept(visitor);
    read = visitor.isUsed();
  }

  @Override
  public void visitMethodCallExpression(
      PsiMethodCallExpression call) {
    if (read || written) {
      return;
    }
    super.visitMethodCallExpression(call);
    PsiReferenceExpression methodExpression =
        call.getMethodExpression();
    PsiExpression qualifier =
        methodExpression.getQualifierExpression();
    VariableUsedVisitor visitor =
        new VariableUsedVisitor(variable);
    if (qualifier != null) {
      qualifier.accept(visitor);
      if (visitor.isUsed()) {
        read = true;
        return;
      }
    }
    PsiExpressionList argumentList = call.getArgumentList();
    PsiExpression[] arguments = argumentList.getExpressions();
    for ( PsiExpression argument : arguments) {
      argument.accept(visitor);
      if (visitor.isUsed()) {
        read = true;
        return;
      }
    }
  }

  @Override
  public void visitNewExpression(
      PsiNewExpression newExpression) {
    if (read || written) {
      return;
    }
    super.visitNewExpression(newExpression);
    PsiExpressionList argumentList =
        newExpression.getArgumentList();
    if (argumentList == null) {
      return;
    }
    PsiExpression[] arguments = argumentList.getExpressions();
    for ( PsiExpression argument : arguments) {
      VariableUsedVisitor visitor =
          new VariableUsedVisitor(variable);
      argument.accept(visitor);
      if (visitor.isUsed()) {
        read = true;
        return;
      }
    }
  }

  @Override
  public void visitArrayInitializerExpression(
      PsiArrayInitializerExpression expression) {
    if (read || written) {
      return;
    }
    super.visitArrayInitializerExpression(expression);
    PsiExpression[] arguments = expression.getInitializers();
    for ( PsiExpression argument : arguments) {
      VariableUsedVisitor visitor =
          new VariableUsedVisitor(variable);
      argument.accept(visitor);
      if (visitor.isUsed()) {
        read = true;
        return;
      }
    }
  }

  @Override
  public void visitReturnStatement(
      PsiReturnStatement returnStatement) {
    if (read || written) {
      return;
    }
    super.visitReturnStatement(returnStatement);
    PsiExpression returnValue = returnStatement.getReturnValue();
    if (returnValue == null) {
      return;
    }
    VariableUsedVisitor visitor =
        new VariableUsedVisitor(variable);
    returnValue.accept(visitor);
    read = visitor.isUsed();
  }

  /**
   * check if variable is used in nested/inner class.
   */
  @Override
  public void visitClass(PsiClass aClass) {
    if (read || written) {
      return;
    }
    super.visitClass(aClass);
    VariableUsedVisitor visitor =
        new VariableUsedVisitor(variable);
    aClass.accept(visitor);
    read = visitor.isUsed();
  }

  public boolean isVariableValueUsed() {
    return read;
  }
}
