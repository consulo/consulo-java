/*
 * Copyright 2003-2015 Dave Griffith, Bas Leijdekkers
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
package com.intellij.java.analysis.impl.codeInspection;

import com.intellij.java.analysis.codeInspection.ParenthesesUtils;
import com.intellij.java.language.psi.*;
import consulo.language.ast.IElementType;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.util.lang.Comparing;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class EquivalenceChecker {
  protected static final Decision EXACTLY_MATCHES = new Decision(true);
  protected static final Decision EXACTLY_UN_MATCHES = new Decision(false);
  private static final EquivalenceChecker ourCanonicalPsiEquivalence = new EquivalenceChecker();

  public static EquivalenceChecker getCanonicalPsiEquivalence() {
    return ourCanonicalPsiEquivalence;
  }

  public static class Decision {
    private final PsiElement myLeftDiff;
    private final PsiElement myRightDiff;
    private final Boolean myExactlyMatches;

    private Decision(boolean exactlyMatches) {
      myExactlyMatches = exactlyMatches;
      myLeftDiff = null;
      myRightDiff = null;
    }

    private Decision(PsiElement leftDiff, PsiElement rightDiff) {
      myExactlyMatches = null;
      myLeftDiff = leftDiff;
      myRightDiff = rightDiff;
    }

    public PsiElement getLeftDiff() {
      return myLeftDiff;
    }

    public PsiElement getRightDiff() {
      return myRightDiff;
    }

    public boolean isExact() {
      return myExactlyMatches != null;
    }

    public boolean getExactlyMatches() {
      return myExactlyMatches != null && myExactlyMatches;
    }

    public boolean isExactUnMatches() {
      return myExactlyMatches != null && !myExactlyMatches;
    }

    private Decision setConcreteIfExactUnMatches(PsiElement left, PsiElement right) {
      return this == EXACTLY_UN_MATCHES ? new Decision(left, right) : this;
    }

    private static Decision exact(boolean exactMatches) {
      return exactMatches ? EXACTLY_MATCHES : EXACTLY_UN_MATCHES;
    }
  }

  public boolean statementsAreEquivalent(@Nullable PsiStatement statement1, @Nullable PsiStatement statement2) {
    return statementsAreEquivalentDecision(statement1, statement2).getExactlyMatches();
  }

  public Decision statementsAreEquivalentDecision(@Nullable PsiStatement statement1, @Nullable PsiStatement statement2) {
    statement1 = ControlFlowUtils.stripBraces(statement1);
    statement2 = ControlFlowUtils.stripBraces(statement2);
    if (statement1 == null) {
      return statement2 == null ? EXACTLY_MATCHES : EXACTLY_UN_MATCHES;
    }
    if (statement2 == null) {
      return EXACTLY_UN_MATCHES;
    }
    if (statement1.getClass() != statement2.getClass()) {
      return EXACTLY_UN_MATCHES;
    }
    if (statement1 instanceof PsiAssertStatement) {
      return assertStatementsAreEquivalentDecision((PsiAssertStatement) statement1, (PsiAssertStatement) statement2);
    }
    if (statement1 instanceof PsiBlockStatement) {
      return blockStatementsAreEquivalentDecision((PsiBlockStatement) statement1, (PsiBlockStatement) statement2);
    }
    if (statement1 instanceof PsiBreakStatement) {
      return breakStatementsAreEquivalentDecision((PsiBreakStatement) statement1, (PsiBreakStatement) statement2);
    }
    if (statement1 instanceof PsiContinueStatement) {
      return continueStatementsAreEquivalentDecision((PsiContinueStatement) statement1, (PsiContinueStatement) statement2);
    }
    if (statement1 instanceof PsiDeclarationStatement) {
      return declarationStatementsAreEquivalentDecision((PsiDeclarationStatement) statement1, (PsiDeclarationStatement) statement2);
    }
    if (statement1 instanceof PsiDoWhileStatement) {
      return doWhileStatementsAreEquivalentDecision((PsiDoWhileStatement) statement1, (PsiDoWhileStatement) statement2);
    }
    if (statement1 instanceof PsiEmptyStatement) {
      return EXACTLY_MATCHES;
    }
    if (statement1 instanceof PsiExpressionListStatement) {
      return expressionListStatementsAreEquivalentDecision((PsiExpressionListStatement) statement1, (PsiExpressionListStatement) statement2);
    }
    if (statement1 instanceof PsiExpressionStatement) {
      return expressionStatementsAreEquivalentDecision((PsiExpressionStatement) statement1, (PsiExpressionStatement) statement2);
    }
    if (statement1 instanceof PsiForStatement) {
      return forStatementsAreEquivalentDecision((PsiForStatement) statement1, (PsiForStatement) statement2);
    }
    if (statement1 instanceof PsiForeachStatement) {
      return forEachStatementsAreEquivalentDecision((PsiForeachStatement) statement1, (PsiForeachStatement) statement2);
    }
    if (statement1 instanceof PsiIfStatement) {
      return ifStatementsAreEquivalentDecision((PsiIfStatement) statement1, (PsiIfStatement) statement2);
    }
    if (statement1 instanceof PsiLabeledStatement) {
      return labeledStatementsAreEquivalentDecision((PsiLabeledStatement) statement1, (PsiLabeledStatement) statement2);
    }
    if (statement1 instanceof PsiReturnStatement) {
      return returnStatementsAreEquivalentDecision((PsiReturnStatement) statement1, (PsiReturnStatement) statement2);
    }
    if (statement1 instanceof PsiSwitchStatement) {
      return switchStatementsAreEquivalentDecision((PsiSwitchStatement) statement1, (PsiSwitchStatement) statement2);
    }
    if (statement1 instanceof PsiSwitchLabelStatement) {
      return switchLabelStatementsAreEquivalentDecision((PsiSwitchLabelStatement) statement1, (PsiSwitchLabelStatement) statement2);
    }
    if (statement1 instanceof PsiSynchronizedStatement) {
      return synchronizedStatementsAreEquivalentDecision((PsiSynchronizedStatement) statement1, (PsiSynchronizedStatement) statement2);
    }
    if (statement1 instanceof PsiThrowStatement) {
      return throwStatementsAreEquivalentDecision((PsiThrowStatement) statement1, (PsiThrowStatement) statement2);
    }
    if (statement1 instanceof PsiTryStatement) {
      return tryStatementsAreEquivalentDecision((PsiTryStatement) statement1, (PsiTryStatement) statement2);
    }
    if (statement1 instanceof PsiWhileStatement) {
      return whileStatementsAreEquivalentDecision((PsiWhileStatement) statement1, (PsiWhileStatement) statement2);
    }
    String text1 = statement1.getText();
    String text2 = statement2.getText();
    return text1.equals(text2) ? EXACTLY_MATCHES : EXACTLY_UN_MATCHES;
  }

  protected Decision declarationStatementsAreEquivalentDecision(PsiDeclarationStatement statement1, PsiDeclarationStatement statement2) {
    PsiElement[] elements1 = statement1.getDeclaredElements();
    List<PsiLocalVariable> vars1 = new ArrayList<>(elements1.length);
    for (PsiElement anElement : elements1) {
      if (anElement instanceof PsiLocalVariable) {
        vars1.add((PsiLocalVariable) anElement);
      }
    }
    PsiElement[] elements2 = statement2.getDeclaredElements();
    List<PsiLocalVariable> vars2 = new ArrayList<>(elements2.length);
    for (PsiElement anElement : elements2) {
      if (anElement instanceof PsiLocalVariable) {
        vars2.add((PsiLocalVariable) anElement);
      }
    }
    int size = vars1.size();
    if (size != vars2.size()) {
      return EXACTLY_UN_MATCHES;
    }
    for (int i = 0; i < size; i++) {
      PsiLocalVariable var1 = vars1.get(i);
      PsiLocalVariable var2 = vars2.get(i);
      if (!localVariablesAreEquivalent(var1, var2).getExactlyMatches()) {
        return EXACTLY_UN_MATCHES;
      }
    }
    return EXACTLY_MATCHES;
  }

  protected Decision localVariablesAreEquivalent(PsiLocalVariable localVariable1, PsiLocalVariable localVariable2) {
    PsiType type1 = localVariable1.getType();
    PsiType type2 = localVariable2.getType();
    if (!typesAreEquivalent(type1, type2)) {
      return EXACTLY_UN_MATCHES;
    }
    String name1 = localVariable1.getName();
    String name2 = localVariable2.getName();
    if (name1 == null) {
      return Decision.exact(name2 == null);
    }
    if (!name1.equals(name2)) {
      return EXACTLY_UN_MATCHES;
    }
    PsiExpression initializer1 = localVariable1.getInitializer();
    PsiExpression initializer2 = localVariable2.getInitializer();
    return expressionsAreEquivalentDecision(initializer1, initializer2).setConcreteIfExactUnMatches(initializer1, initializer2);
  }

  protected Decision tryStatementsAreEquivalentDecision(PsiTryStatement statement1, PsiTryStatement statement2) {
    PsiCodeBlock tryBlock1 = statement1.getTryBlock();
    PsiCodeBlock tryBlock2 = statement2.getTryBlock();
    if (!codeBlocksAreEquivalentDecision(tryBlock1, tryBlock2).getExactlyMatches()) {
      return EXACTLY_UN_MATCHES;
    }
    PsiCodeBlock finallyBlock1 = statement1.getFinallyBlock();
    PsiCodeBlock finallyBlock2 = statement2.getFinallyBlock();
    if (!codeBlocksAreEquivalentDecision(finallyBlock1, finallyBlock2).getExactlyMatches()) {
      return EXACTLY_UN_MATCHES;
    }
    PsiCodeBlock[] catchBlocks1 = statement1.getCatchBlocks();
    PsiCodeBlock[] catchBlocks2 = statement2.getCatchBlocks();
    if (catchBlocks1.length != catchBlocks2.length) {
      return EXACTLY_UN_MATCHES;
    }
    for (int i = 0; i < catchBlocks2.length; i++) {
      if (!codeBlocksAreEquivalentDecision(catchBlocks1[i], catchBlocks2[i]).getExactlyMatches()) {
        return EXACTLY_UN_MATCHES;
      }
    }
    PsiResourceList resourceList1 = statement1.getResourceList();
    PsiResourceList resourceList2 = statement2.getResourceList();
    if (resourceList1 != null) {
      if (resourceList2 == null) {
        return EXACTLY_UN_MATCHES;
      }
      if (resourceList1.getResourceVariablesCount() != resourceList2.getResourceVariablesCount()) {
        return EXACTLY_UN_MATCHES;
      }
      List<PsiResourceListElement> resources1 = PsiTreeUtil.getChildrenOfTypeAsList(resourceList1, PsiResourceListElement.class);
      List<PsiResourceListElement> resources2 = PsiTreeUtil.getChildrenOfTypeAsList(resourceList2, PsiResourceListElement.class);
      for (int i = 0, size = resources1.size(); i < size; i++) {
        PsiResourceListElement resource1 = resources1.get(i);
        PsiResourceListElement resource2 = resources2.get(i);
        if (resource1 instanceof PsiResourceVariable && resource2 instanceof PsiResourceVariable) {
          if (!localVariablesAreEquivalent((PsiLocalVariable) resource1, (PsiLocalVariable) resource2).getExactlyMatches()) {
            return EXACTLY_UN_MATCHES;
          }
        } else if (resource1 instanceof PsiResourceExpression && resource2 instanceof PsiResourceExpression) {
          if (!expressionsAreEquivalentDecision(((PsiResourceExpression) resource1).getExpression(), ((PsiResourceExpression) resource2).getExpression()).getExactlyMatches()) {
            return EXACTLY_UN_MATCHES;
          }
        } else {
          return EXACTLY_UN_MATCHES;
        }
      }
    } else if (resourceList2 != null) {
      return EXACTLY_UN_MATCHES;
    }
    PsiParameter[] catchParameters1 = statement1.getCatchBlockParameters();
    PsiParameter[] catchParameters2 = statement2.getCatchBlockParameters();
    if (catchParameters1.length != catchParameters2.length) {
      return EXACTLY_UN_MATCHES;
    }
    for (int i = 0; i < catchParameters2.length; i++) {
      if (!parametersAreEquivalent(catchParameters2[i], catchParameters1[i]).getExactlyMatches()) {
        return EXACTLY_UN_MATCHES;
      }
    }
    return EXACTLY_MATCHES;
  }

  protected Decision parametersAreEquivalent(PsiParameter parameter1, PsiParameter parameter2) {
    PsiType type1 = parameter1.getType();
    PsiType type2 = parameter2.getType();
    if (!typesAreEquivalent(type1, type2)) {
      return EXACTLY_UN_MATCHES;
    }
    String name1 = parameter1.getName();
    String name2 = parameter2.getName();
    if (name1 == null) {
      return Decision.exact(name2 == null);
    }
    return Decision.exact(name1.equals(name2));
  }

  public boolean typesAreEquivalent(@Nullable PsiType type1, @Nullable PsiType type2) {
    if (type1 == null) {
      return type2 == null;
    }
    if (type2 == null) {
      return false;
    }
    String type1Text = type1.getCanonicalText();
    String type2Text = type2.getCanonicalText();
    return type1Text.equals(type2Text);
  }

  protected Decision whileStatementsAreEquivalentDecision(PsiWhileStatement statement1, PsiWhileStatement statement2) {
    PsiExpression condition1 = statement1.getCondition();
    PsiExpression condition2 = statement2.getCondition();
    PsiStatement body1 = statement1.getBody();
    PsiStatement body2 = statement2.getBody();
    Decision conditionEquivalence = expressionsAreEquivalentDecision(condition1, condition2);
    Decision bodyEquivalence = statementsAreEquivalentDecision(body1, body2);

    return getComplexElementDecision(bodyEquivalence, conditionEquivalence, body1, body2, condition1, condition2);
  }

  protected Decision forStatementsAreEquivalentDecision(PsiForStatement statement1, PsiForStatement statement2) {
    PsiExpression condition1 = statement1.getCondition();
    PsiExpression condition2 = statement2.getCondition();
    if (!expressionsAreEquivalentDecision(condition1, condition2).getExactlyMatches()) {
      return EXACTLY_UN_MATCHES;
    }
    PsiStatement initialization1 = statement1.getInitialization();
    PsiStatement initialization2 = statement2.getInitialization();
    if (!statementsAreEquivalentDecision(initialization1, initialization2).getExactlyMatches()) {
      return EXACTLY_UN_MATCHES;
    }
    PsiStatement update1 = statement1.getUpdate();
    PsiStatement update2 = statement2.getUpdate();
    if (!statementsAreEquivalentDecision(update1, update2).getExactlyMatches()) {
      return EXACTLY_UN_MATCHES;
    }
    PsiStatement body1 = statement1.getBody();
    PsiStatement body2 = statement2.getBody();
    return statementsAreEquivalentDecision(body1, body2).setConcreteIfExactUnMatches(body1, body2);
  }

  protected Decision forEachStatementsAreEquivalentDecision(PsiForeachStatement statement1, PsiForeachStatement statement2) {
    PsiExpression value1 = statement1.getIteratedValue();
    PsiExpression value2 = statement2.getIteratedValue();
    if (!expressionsAreEquivalentDecision(value1, value2).getExactlyMatches()) {
      return EXACTLY_UN_MATCHES;
    }
    PsiParameter parameter1 = statement1.getIterationParameter();
    PsiParameter parameter2 = statement1.getIterationParameter();
    String name1 = parameter1.getName();
    if (name1 == null) {
      return Decision.exact(parameter2.getName() == null);
    }
    if (!name1.equals(parameter2.getName())) {
      return EXACTLY_UN_MATCHES;
    }
    PsiType type1 = parameter1.getType();
    if (!type1.equals(parameter2.getType())) {
      return EXACTLY_UN_MATCHES;
    }
    PsiStatement body1 = statement1.getBody();
    PsiStatement body2 = statement2.getBody();
    return statementsAreEquivalentDecision(body1, body2).setConcreteIfExactUnMatches(body1, body2);
  }

  protected Decision switchStatementsAreEquivalentDecision(PsiSwitchStatement statement1, PsiSwitchStatement statement2) {
    PsiExpression switchExpression1 = statement1.getExpression();
    PsiExpression switchExpression2 = statement2.getExpression();
    PsiCodeBlock body1 = statement1.getBody();
    PsiCodeBlock body2 = statement2.getBody();
    Decision bodyEq = codeBlocksAreEquivalentDecision(body1, body2);
    if (bodyEq != EXACTLY_MATCHES) {
      return EXACTLY_UN_MATCHES;
    }
    return expressionsAreEquivalentDecision(switchExpression1, switchExpression2).setConcreteIfExactUnMatches(switchExpression1, switchExpression2);
  }

  protected Decision doWhileStatementsAreEquivalentDecision(PsiDoWhileStatement statement1, PsiDoWhileStatement statement2) {
    PsiExpression condition1 = statement1.getCondition();
    PsiExpression condition2 = statement2.getCondition();
    PsiStatement body1 = statement1.getBody();
    PsiStatement body2 = statement2.getBody();
    Decision conditionEq = expressionsAreEquivalentDecision(condition1, condition2);
    Decision bodyEq = statementsAreEquivalentDecision(body1, body2);
    return getComplexElementDecision(bodyEq, conditionEq, body1, body2, condition1, condition2);
  }

  protected Decision assertStatementsAreEquivalentDecision(PsiAssertStatement statement1, PsiAssertStatement statement2) {
    PsiExpression condition1 = statement1.getAssertCondition();
    PsiExpression condition2 = statement2.getAssertCondition();
    PsiExpression description1 = statement1.getAssertDescription();
    PsiExpression description2 = statement2.getAssertDescription();
    Decision condEq = expressionsAreEquivalentDecision(condition1, condition2);
    Decision exprEq = expressionsAreEquivalentDecision(description1, description2);
    return getComplexElementDecision(condEq, exprEq, condition1, condition2, description1, description2);
  }

  protected Decision synchronizedStatementsAreEquivalentDecision(PsiSynchronizedStatement statement1, PsiSynchronizedStatement statement2) {
    PsiExpression lock1 = statement1.getLockExpression();
    PsiExpression lock2 = statement2.getLockExpression();
    PsiCodeBlock body1 = statement1.getBody();
    PsiCodeBlock body2 = statement2.getBody();
    Decision lockEq = expressionsAreEquivalentDecision(lock1, lock2);
    Decision blockEq = codeBlocksAreEquivalentDecision(body1, body2);
    return getComplexElementDecision(blockEq, lockEq, body1, body2, lock1, lock2);
  }

  protected Decision blockStatementsAreEquivalentDecision(PsiBlockStatement statement1, PsiBlockStatement statement2) {
    PsiCodeBlock block1 = statement1.getCodeBlock();
    PsiCodeBlock block2 = statement2.getCodeBlock();
    return codeBlocksAreEquivalentDecision(block1, block2);
  }

  protected Decision breakStatementsAreEquivalentDecision(PsiBreakStatement statement1, PsiBreakStatement statement2) {
    PsiIdentifier identifier1 = statement1.getLabelIdentifier();
    PsiIdentifier identifier2 = statement2.getLabelIdentifier();
    if (identifier1 == null) {
      return Decision.exact(identifier2 == null);
    }
    if (identifier2 == null) {
      return EXACTLY_UN_MATCHES;
    }
    String text1 = identifier1.getText();
    String text2 = identifier2.getText();
    return Decision.exact(text1.equals(text2));
  }

  protected Decision continueStatementsAreEquivalentDecision(PsiContinueStatement statement1, PsiContinueStatement statement2) {
    PsiIdentifier identifier1 = statement1.getLabelIdentifier();
    PsiIdentifier identifier2 = statement2.getLabelIdentifier();
    if (identifier1 == null) {
      return Decision.exact(identifier2 == null);
    }
    if (identifier2 == null) {
      return EXACTLY_UN_MATCHES;
    }
    String text1 = identifier1.getText();
    String text2 = identifier2.getText();
    return Decision.exact(text1.equals(text2));
  }

  protected Decision switchLabelStatementsAreEquivalentDecision(PsiSwitchLabelStatement statement1, PsiSwitchLabelStatement statement2) {
    if (statement1.isDefaultCase()) {
      return Decision.exact(statement2.isDefaultCase());
    }
    if (statement2.isDefaultCase()) {
      return EXACTLY_UN_MATCHES;
    }
    PsiExpression caseExpression1 = statement1.getCaseValue();
    PsiExpression caseExpression2 = statement2.getCaseValue();
    return expressionsAreEquivalentDecision(caseExpression1, caseExpression2).setConcreteIfExactUnMatches(caseExpression1, caseExpression2);
  }

  protected Decision labeledStatementsAreEquivalentDecision(PsiLabeledStatement statement1, PsiLabeledStatement statement2) {
    PsiIdentifier identifier1 = statement1.getLabelIdentifier();
    PsiIdentifier identifier2 = statement2.getLabelIdentifier();
    String text1 = identifier1.getText();
    String text2 = identifier2.getText();
    return Decision.exact(text1.equals(text2));
  }

  public boolean codeBlocksAreEquivalent(@Nullable PsiCodeBlock block1, @Nullable PsiCodeBlock block2) {
    return codeBlocksAreEquivalentDecision(block1, block2).getExactlyMatches();
  }

  protected Decision codeBlocksAreEquivalentDecision(@Nullable PsiCodeBlock block1, @Nullable PsiCodeBlock block2) {
    if (block1 == null && block2 == null) {
      return EXACTLY_MATCHES;
    }
    if (block1 == null || block2 == null) {
      return EXACTLY_UN_MATCHES;
    }
    PsiStatement[] statements1 = block1.getStatements();
    PsiStatement[] statements2 = block2.getStatements();
    if (statements2.length != statements1.length) {
      return EXACTLY_UN_MATCHES;
    }
    for (int i = 0; i < statements2.length; i++) {
      if (!statementsAreEquivalentDecision(statements2[i], statements1[i]).getExactlyMatches()) {
        return EXACTLY_UN_MATCHES;
      }
    }
    return EXACTLY_MATCHES;
  }

  protected Decision ifStatementsAreEquivalentDecision(PsiIfStatement statement1, PsiIfStatement statement2) {
    PsiExpression condition1 = statement1.getCondition();
    PsiExpression condition2 = statement2.getCondition();
    PsiStatement thenBranch1 = statement1.getThenBranch();
    PsiStatement thenBranch2 = statement2.getThenBranch();
    PsiStatement elseBranch1 = statement1.getElseBranch();
    PsiStatement elseBranch2 = statement2.getElseBranch();
    Decision conditionEq = expressionsAreEquivalentDecision(condition1, condition2);
    Decision thenEq = statementsAreEquivalentDecision(thenBranch1, thenBranch2);
    Decision elseEq = statementsAreEquivalentDecision(elseBranch1, elseBranch2);
    if (conditionEq == EXACTLY_MATCHES && thenEq == EXACTLY_MATCHES && elseEq == EXACTLY_MATCHES) {
      return EXACTLY_MATCHES;
    }
    return EXACTLY_UN_MATCHES;
  }

  protected Decision expressionStatementsAreEquivalentDecision(PsiExpressionStatement statement1, PsiExpressionStatement statement2) {
    PsiExpression expression1 = statement1.getExpression();
    PsiExpression expression2 = statement2.getExpression();
    return expressionsAreEquivalentDecision(expression1, expression2);
  }

  protected Decision returnStatementsAreEquivalentDecision(PsiReturnStatement statement1, PsiReturnStatement statement2) {
    PsiExpression returnValue1 = statement1.getReturnValue();
    PsiExpression returnValue2 = statement2.getReturnValue();
    Decision decision = expressionsAreEquivalentDecision(returnValue1, returnValue2);
    if (decision.isExactUnMatches()) {
      return new Decision(returnValue1, returnValue2);
    }
    return decision;
  }

  protected Decision throwStatementsAreEquivalentDecision(PsiThrowStatement statement1, PsiThrowStatement statement2) {
    PsiExpression exception1 = statement1.getException();
    PsiExpression exception2 = statement2.getException();
    return expressionsAreEquivalentDecision(exception1, exception2);
  }

  protected Decision expressionListStatementsAreEquivalentDecision(PsiExpressionListStatement statement1, PsiExpressionListStatement statement2) {
    PsiExpressionList expressionList1 = statement1.getExpressionList();
    PsiExpression[] expressions1 = expressionList1.getExpressions();
    PsiExpressionList expressionList2 = statement2.getExpressionList();
    PsiExpression[] expressions2 = expressionList2.getExpressions();
    return expressionListsAreEquivalent(expressions1, expressions2);
  }

  public boolean expressionsAreEquivalent(@Nullable PsiExpression expression1, @Nullable PsiExpression expression2) {
    return expressionsAreEquivalentDecision(expression1, expression2).getExactlyMatches();
  }

  public Decision expressionsAreEquivalentDecision(@Nullable PsiExpression expression1, @Nullable PsiExpression expression2) {
    expression1 = ParenthesesUtils.stripParentheses(expression1);
    expression2 = ParenthesesUtils.stripParentheses(expression2);
    if (expression1 == null) {
      return Decision.exact(expression2 == null);
    }
    if (expression2 == null) {
      return EXACTLY_UN_MATCHES;
    }
    if (expression1.getClass() != expression2.getClass()) {
      return EXACTLY_UN_MATCHES;
    }
    if (expression1 instanceof PsiThisExpression) {
      return EXACTLY_MATCHES;
    }
    if (expression1 instanceof PsiSuperExpression) {
      return EXACTLY_MATCHES;
    }
    if (expression1 instanceof PsiLiteralExpression) {
      return literalExpressionsAreEquivalentDecision((PsiLiteralExpression) expression1, (PsiLiteralExpression) expression2);
    }
    if (expression1 instanceof PsiClassObjectAccessExpression) {
      return classObjectAccessExpressionsAreEquivalentDecision((PsiClassObjectAccessExpression) expression1, (PsiClassObjectAccessExpression) expression2);
    }
    if (expression1 instanceof PsiReferenceExpression) {
      return referenceExpressionsAreEquivalentDecision((PsiReferenceExpression) expression1, (PsiReferenceExpression) expression2);
    }
    if (expression1 instanceof PsiMethodCallExpression) {
      return methodCallExpressionsAreEquivalentDecision((PsiMethodCallExpression) expression1, (PsiMethodCallExpression) expression2);
    }
    if (expression1 instanceof PsiNewExpression) {
      return newExpressionsAreEquivalentDecision((PsiNewExpression) expression1, (PsiNewExpression) expression2);
    }
    if (expression1 instanceof PsiArrayInitializerExpression) {
      return arrayInitializerExpressionsAreEquivalentDecision((PsiArrayInitializerExpression) expression1, (PsiArrayInitializerExpression) expression2);
    }
    if (expression1 instanceof PsiTypeCastExpression) {
      return typeCastExpressionsAreEquivalentDecision((PsiTypeCastExpression) expression1, (PsiTypeCastExpression) expression2);
    }
    if (expression1 instanceof PsiArrayAccessExpression) {
      return arrayAccessExpressionsAreEquivalentDecision((PsiArrayAccessExpression) expression2, (PsiArrayAccessExpression) expression1);
    }
    if (expression1 instanceof PsiPrefixExpression) {
      return prefixExpressionsAreEquivalentDecision((PsiPrefixExpression) expression1, (PsiPrefixExpression) expression2);
    }
    if (expression1 instanceof PsiPostfixExpression) {
      return postfixExpressionsAreEquivalentDecision((PsiPostfixExpression) expression1, (PsiPostfixExpression) expression2);
    }
    if (expression1 instanceof PsiPolyadicExpression) {
      return polyadicExpressionsAreEquivalentDecision((PsiPolyadicExpression) expression1, (PsiPolyadicExpression) expression2);
    }
    if (expression1 instanceof PsiAssignmentExpression) {
      return assignmentExpressionsAreEquivalentDecision((PsiAssignmentExpression) expression1, (PsiAssignmentExpression) expression2);
    }
    if (expression1 instanceof PsiConditionalExpression) {
      return conditionalExpressionsAreEquivalentDecision((PsiConditionalExpression) expression1, (PsiConditionalExpression) expression2);
    }
    if (expression1 instanceof PsiInstanceOfExpression) {
      return instanceOfExpressionsAreEquivalentDecision((PsiInstanceOfExpression) expression1, (PsiInstanceOfExpression) expression2);
    }
    return EXACTLY_UN_MATCHES;
  }

  protected Decision literalExpressionsAreEquivalentDecision(PsiLiteralExpression expression1, PsiLiteralExpression expression2) {
    Object value1 = expression1.getValue();
    Object value2 = expression2.getValue();
    if (value1 == null) {
      return Decision.exact(value2 == null);
    }
    if (value2 == null) {
      return EXACTLY_UN_MATCHES;
    }
    return Decision.exact(value1.equals(value2));
  }

  protected Decision classObjectAccessExpressionsAreEquivalentDecision(PsiClassObjectAccessExpression expression1, PsiClassObjectAccessExpression expression2) {
    PsiTypeElement operand1 = expression1.getOperand();
    PsiTypeElement operand2 = expression2.getOperand();
    return typeElementsAreEquivalent(operand1, operand2);
  }

  protected Decision referenceExpressionsAreEquivalentDecision(PsiReferenceExpression referenceExpression1, PsiReferenceExpression referenceExpression2) {
    PsiElement element1 = referenceExpression1.resolve();
    PsiElement element2 = referenceExpression2.resolve();
    if (element1 != null) {
      if (!element1.equals(element2)) {
        return EXACTLY_UN_MATCHES;
      }
    } else {
      return EXACTLY_UN_MATCHES; // incomplete code
    }
    if (element1 instanceof PsiMember) {
      PsiMember member1 = (PsiMember) element1;
      if (member1.hasModifierProperty(PsiModifier.STATIC)) {
        return EXACTLY_MATCHES;
      }
      if (member1 instanceof PsiClass) {
        return EXACTLY_MATCHES;
      }
    } else {
      return EXACTLY_MATCHES;
    }
    PsiExpression qualifier1 = referenceExpression1.getQualifierExpression();
    PsiExpression qualifier2 = referenceExpression2.getQualifierExpression();
    if (qualifier1 != null && !(qualifier1 instanceof PsiThisExpression || qualifier1 instanceof PsiSuperExpression)) {
      if (qualifier2 == null) {
        return EXACTLY_UN_MATCHES;
      }
      if (!expressionsAreEquivalentDecision(qualifier1, qualifier2).getExactlyMatches()) {
        return EXACTLY_UN_MATCHES;
      }
    } else {
      if (qualifier2 != null && !(qualifier2 instanceof PsiThisExpression || qualifier2 instanceof PsiSuperExpression)) {
        return EXACTLY_UN_MATCHES;
      }
    }
    return EXACTLY_MATCHES;
  }

  protected Decision instanceOfExpressionsAreEquivalentDecision(PsiInstanceOfExpression instanceOfExpression1, PsiInstanceOfExpression instanceOfExpression2) {
    PsiExpression operand1 = instanceOfExpression1.getOperand();
    PsiExpression operand2 = instanceOfExpression2.getOperand();
    if (!expressionsAreEquivalentDecision(operand1, operand2).getExactlyMatches()) {
      return EXACTLY_UN_MATCHES;
    }
    PsiTypeElement typeElement1 = instanceOfExpression1.getCheckType();
    PsiTypeElement typeElement2 = instanceOfExpression2.getCheckType();
    return typeElementsAreEquivalent(typeElement1, typeElement2);
  }

  protected Decision typeElementsAreEquivalent(PsiTypeElement typeElement1, PsiTypeElement typeElement2) {
    if (typeElement1 == null) {
      return Decision.exact(typeElement2 == null);
    }
    if (typeElement2 == null) {
      return EXACTLY_UN_MATCHES;
    }
    PsiType type1 = typeElement1.getType();
    PsiType type2 = typeElement2.getType();
    return Decision.exact(typesAreEquivalent(type1, type2));
  }

  protected Decision methodCallExpressionsAreEquivalentDecision(PsiMethodCallExpression methodCallExpression1, PsiMethodCallExpression methodCallExpression2) {
    PsiReferenceExpression methodExpression1 = methodCallExpression1.getMethodExpression();
    PsiReferenceExpression methodExpression2 = methodCallExpression2.getMethodExpression();
    if (!expressionsAreEquivalentDecision(methodExpression1, methodExpression2).getExactlyMatches()) {
      return EXACTLY_UN_MATCHES;
    }
    PsiExpressionList argumentList1 = methodCallExpression1.getArgumentList();
    PsiExpression[] args1 = argumentList1.getExpressions();
    PsiExpressionList argumentList2 = methodCallExpression2.getArgumentList();
    PsiExpression[] args2 = argumentList2.getExpressions();
    Decision decision = expressionListsAreEquivalent(args1, args2);

    if (args1.length != 0 && (!decision.isExact() || !decision.isExactUnMatches())) {
      PsiElement leftDiff = decision.getLeftDiff();
      PsiExpression lastArg = args1[args1.length - 1];
      if (Comparing.equal(leftDiff, lastArg)) {
        PsiType type1 = lastArg.getType();
        PsiType type2 = args2[args2.length - 1].getType();
        if (type2 instanceof PsiArrayType && !(type1 instanceof PsiArrayType)) {
          return EXACTLY_UN_MATCHES;
        }
        if (type1 instanceof PsiArrayType && !(type2 instanceof PsiArrayType)) {
          return EXACTLY_UN_MATCHES;
        }
      }
    }

    return decision;
  }

  protected Decision newExpressionsAreEquivalentDecision(PsiNewExpression newExpression1, PsiNewExpression newExpression2) {
    PsiJavaCodeReferenceElement classReference1 = newExpression1.getClassReference();
    PsiJavaCodeReferenceElement classReference2 = newExpression2.getClassReference();
    if (classReference1 == null || classReference2 == null) {
      return EXACTLY_UN_MATCHES;
    }
    PsiElement target1 = classReference1.resolve();
    if (target1 == null) {
      return EXACTLY_UN_MATCHES;
    }
    PsiElement target2 = classReference2.resolve();
    if (!target1.equals(target2)) {
      return EXACTLY_UN_MATCHES;
    }
    PsiExpression[] arrayDimensions1 = newExpression1.getArrayDimensions();
    PsiExpression[] arrayDimensions2 = newExpression2.getArrayDimensions();
    if (!expressionListsAreEquivalent(arrayDimensions1, arrayDimensions2).getExactlyMatches()) {
      return EXACTLY_UN_MATCHES;
    }
    PsiArrayInitializerExpression arrayInitializer1 = newExpression1.getArrayInitializer();
    PsiArrayInitializerExpression arrayInitializer2 = newExpression2.getArrayInitializer();
    if (!expressionsAreEquivalentDecision(arrayInitializer1, arrayInitializer2).getExactlyMatches()) {
      return EXACTLY_UN_MATCHES;
    }
    PsiMethod constructor1 = newExpression1.resolveConstructor();
    PsiMethod constructor2 = newExpression2.resolveConstructor();
    if (!Comparing.equal(constructor1, constructor2)) {
      return EXACTLY_UN_MATCHES;
    }
    PsiExpression qualifier1 = newExpression1.getQualifier();
    PsiExpression qualifier2 = newExpression2.getQualifier();
    if (!expressionsAreEquivalentDecision(qualifier1, qualifier2).getExactlyMatches()) {
      return EXACTLY_UN_MATCHES;
    }
    PsiExpressionList argumentList1 = newExpression1.getArgumentList();
    PsiExpression[] args1 = argumentList1 == null ? null : argumentList1.getExpressions();
    PsiExpressionList argumentList2 = newExpression2.getArgumentList();
    PsiExpression[] args2 = argumentList2 == null ? null : argumentList2.getExpressions();
    return expressionListsAreEquivalent(args1, args2);
  }

  protected Decision arrayInitializerExpressionsAreEquivalentDecision(PsiArrayInitializerExpression arrayInitializerExpression1,
                                                                      PsiArrayInitializerExpression arrayInitializerExpression2) {
    PsiExpression[] initializers1 = arrayInitializerExpression1.getInitializers();
    PsiExpression[] initializers2 = arrayInitializerExpression2.getInitializers();
    return expressionListsAreEquivalent(initializers1, initializers2);
  }

  protected Decision typeCastExpressionsAreEquivalentDecision(PsiTypeCastExpression typeCastExpression1, PsiTypeCastExpression typeCastExpression2) {
    PsiTypeElement typeElement1 = typeCastExpression1.getCastType();
    PsiTypeElement typeElement2 = typeCastExpression2.getCastType();
    if (!typeElementsAreEquivalent(typeElement1, typeElement2).getExactlyMatches()) {
      return EXACTLY_UN_MATCHES;
    }
    PsiExpression operand1 = typeCastExpression1.getOperand();
    PsiExpression operand2 = typeCastExpression2.getOperand();
    if (operand1 instanceof PsiFunctionalExpression || operand2 instanceof PsiFunctionalExpression) {
      return EXACTLY_UN_MATCHES;
    }
    return expressionsAreEquivalentDecision(operand1, operand2).setConcreteIfExactUnMatches(operand1, operand2);
  }

  protected Decision arrayAccessExpressionsAreEquivalentDecision(PsiArrayAccessExpression arrayAccessExpression1, PsiArrayAccessExpression arrayAccessExpression2) {
    PsiExpression arrayExpression2 = arrayAccessExpression1.getArrayExpression();
    PsiExpression arrayExpression1 = arrayAccessExpression2.getArrayExpression();
    PsiExpression indexExpression2 = arrayAccessExpression1.getIndexExpression();
    PsiExpression indexExpression1 = arrayAccessExpression2.getIndexExpression();
    Decision arrayExpressionEq = expressionsAreEquivalentDecision(arrayExpression2, arrayExpression1);
    if (arrayExpressionEq != EXACTLY_MATCHES) {
      return EXACTLY_UN_MATCHES;
    }
    return expressionsAreEquivalentDecision(indexExpression1, indexExpression2).setConcreteIfExactUnMatches(indexExpression1, indexExpression2);
  }

  protected Decision prefixExpressionsAreEquivalentDecision(PsiPrefixExpression prefixExpression1, PsiPrefixExpression prefixExpression2) {
    IElementType tokenType1 = prefixExpression1.getOperationTokenType();
    if (!tokenType1.equals(prefixExpression2.getOperationTokenType())) {
      return EXACTLY_UN_MATCHES;
    }
    PsiExpression operand1 = prefixExpression1.getOperand();
    PsiExpression operand2 = prefixExpression2.getOperand();
    return expressionsAreEquivalentDecision(operand1, operand2);
  }

  protected Decision postfixExpressionsAreEquivalentDecision(PsiPostfixExpression postfixExpression1, PsiPostfixExpression postfixExpression2) {
    IElementType tokenType1 = postfixExpression1.getOperationTokenType();
    if (!tokenType1.equals(postfixExpression2.getOperationTokenType())) {
      return EXACTLY_UN_MATCHES;
    }
    PsiExpression operand1 = postfixExpression1.getOperand();
    PsiExpression operand2 = postfixExpression2.getOperand();
    return expressionsAreEquivalentDecision(operand1, operand2);
  }

  protected Decision polyadicExpressionsAreEquivalentDecision(PsiPolyadicExpression polyadicExpression1, PsiPolyadicExpression polyadicExpression2) {
    IElementType tokenType1 = polyadicExpression1.getOperationTokenType();
    IElementType tokenType2 = polyadicExpression2.getOperationTokenType();
    if (!tokenType1.equals(tokenType2)) {
      return EXACTLY_UN_MATCHES;
    }
    PsiExpression[] operands1 = polyadicExpression1.getOperands();
    PsiExpression[] operands2 = polyadicExpression2.getOperands();
    if (operands1.length != operands2.length) {
      return EXACTLY_UN_MATCHES;
    }

    Decision incompleteDecision = null;
    for (int i = 0; i < operands1.length; i++) {
      Decision decisionForCurrentOperand = expressionsAreEquivalentDecision(operands1[i], operands2[i]);
      if (!decisionForCurrentOperand.getExactlyMatches()) {
        if (incompleteDecision == null) {
          incompleteDecision = decisionForCurrentOperand.isExactUnMatches() ? new Decision(operands1[i], operands2[i]) : decisionForCurrentOperand;
        } else {
          return EXACTLY_UN_MATCHES;
        }
      }
    }
    return incompleteDecision != null ? incompleteDecision : EXACTLY_MATCHES;
  }

  protected Decision assignmentExpressionsAreEquivalentDecision(PsiAssignmentExpression assignmentExpression1, PsiAssignmentExpression assignmentExpression2) {
    IElementType tokenType1 = assignmentExpression1.getOperationTokenType();
    if (!tokenType1.equals(assignmentExpression2.getOperationTokenType())) {
      return EXACTLY_UN_MATCHES;
    }
    PsiExpression lhs1 = assignmentExpression1.getLExpression();
    PsiExpression lhs2 = assignmentExpression2.getLExpression();
    PsiExpression rhs1 = assignmentExpression1.getRExpression();
    PsiExpression rhs2 = assignmentExpression2.getRExpression();
    Decision leftEq = expressionsAreEquivalentDecision(lhs1, lhs2);
    Decision rightEq = expressionsAreEquivalentDecision(rhs1, rhs2);
    return getComplexElementDecision(leftEq, rightEq, lhs1, lhs2, rhs1, rhs2);
  }

  protected Decision conditionalExpressionsAreEquivalentDecision(PsiConditionalExpression conditionalExpression1, PsiConditionalExpression conditionalExpression2) {
    PsiExpression condition1 = conditionalExpression1.getCondition();
    PsiExpression condition2 = conditionalExpression2.getCondition();
    PsiExpression thenExpression1 = conditionalExpression1.getThenExpression();
    PsiExpression thenExpression2 = conditionalExpression2.getThenExpression();
    PsiExpression elseExpression1 = conditionalExpression1.getElseExpression();
    PsiExpression elseExpression2 = conditionalExpression2.getElseExpression();
    if (expressionsAreEquivalentDecision(condition1, condition2) == EXACTLY_MATCHES &&
        expressionsAreEquivalentDecision(thenExpression1, thenExpression2) == EXACTLY_MATCHES &&
        expressionsAreEquivalentDecision(elseExpression1, elseExpression2) == EXACTLY_MATCHES) {
      return EXACTLY_MATCHES;
    }
    return EXACTLY_UN_MATCHES;
  }

  protected Decision expressionListsAreEquivalent(@Nullable PsiExpression[] expressions1, @Nullable PsiExpression[] expressions2) {
    if (expressions1 == null && expressions2 == null) {
      return Decision.exact(true);
    }
    if (expressions1 == null || expressions2 == null) {
      return EXACTLY_UN_MATCHES;
    }
    if (expressions1.length != expressions2.length) {
      return EXACTLY_UN_MATCHES;
    }

    Decision oneUnMatchedDecision = null;
    for (int i = 0; i < expressions1.length; i++) {
      Decision currentDecision = expressionsAreEquivalentDecision(expressions1[i], expressions2[i]);
      if (!currentDecision.getExactlyMatches()) {
        if (oneUnMatchedDecision == null) {
          oneUnMatchedDecision = currentDecision.isExactUnMatches() ? new Decision(expressions1[i], expressions2[i]) : currentDecision;
        } else {
          return EXACTLY_UN_MATCHES;
        }
      }
    }
    return oneUnMatchedDecision == null ? EXACTLY_MATCHES : oneUnMatchedDecision;
  }

  private Decision getComplexElementDecision(Decision equivalence1, Decision equivalence2, PsiElement left1, PsiElement right1, PsiElement left2, PsiElement right2) {
    if (equivalence2 == EXACTLY_MATCHES) {
      if (equivalence1 == EXACTLY_MATCHES) {
        return EXACTLY_MATCHES;
      } else if (equivalence1 == EXACTLY_UN_MATCHES) {
        return new Decision(left1, right1);
      }
    } else if (equivalence2 == EXACTLY_UN_MATCHES) {
      if (equivalence1 == EXACTLY_UN_MATCHES) {
        return EXACTLY_UN_MATCHES;
      } else if (equivalence1 == EXACTLY_MATCHES) {
        return new Decision(left2, right2);
      }
    }
    return EXACTLY_UN_MATCHES;
  }
}