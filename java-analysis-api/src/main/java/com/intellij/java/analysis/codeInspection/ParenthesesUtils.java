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
package com.intellij.java.analysis.codeInspection;

import com.intellij.java.language.psi.*;
import consulo.language.ast.IElementType;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import org.jspecify.annotations.Nullable;
import org.jetbrains.annotations.Contract;

import java.util.HashMap;
import java.util.Map;

public class ParenthesesUtils {

  public static final Map<IElementType, IElementType> tokenMap = new HashMap<>();

  private ParenthesesUtils() {
  }

  public static final int PARENTHESIZED_PRECEDENCE = 0;
  public static final int LITERAL_PRECEDENCE = 0;
  public static final int METHOD_CALL_PRECEDENCE = 1;
  public static final int POSTFIX_PRECEDENCE = 2;
  public static final int PREFIX_PRECEDENCE = 3;
  public static final int TYPE_CAST_PRECEDENCE = 4;
  public static final int MULTIPLICATIVE_PRECEDENCE = 5;
  public static final int ADDITIVE_PRECEDENCE = 6;
  public static final int SHIFT_PRECEDENCE = 7;
  public static final int RELATIONAL_PRECEDENCE = 8;
  public static final int EQUALITY_PRECEDENCE = 9;
  public static final int BINARY_AND_PRECEDENCE = 10;
  public static final int BINARY_XOR_PRECEDENCE = 11;
  public static final int BINARY_OR_PRECEDENCE = 12;
  public static final int AND_PRECEDENCE = 13;
  public static final int OR_PRECEDENCE = 14;
  public static final int CONDITIONAL_PRECEDENCE = 15;
  public static final int ASSIGNMENT_PRECEDENCE = 16;
  public static final int NUM_PRECEDENCES = 17;

  private static final Map<IElementType, Integer> s_binaryOperatorPrecedence = new HashMap<>(NUM_PRECEDENCES);


  static {
    tokenMap.put(JavaTokenType.PLUSEQ, JavaTokenType.PLUS);
    tokenMap.put(JavaTokenType.MINUSEQ, JavaTokenType.MINUS);
    tokenMap.put(JavaTokenType.ASTERISKEQ, JavaTokenType.ASTERISK);
    tokenMap.put(JavaTokenType.DIVEQ, JavaTokenType.DIV);
    tokenMap.put(JavaTokenType.ANDEQ, JavaTokenType.AND);
    tokenMap.put(JavaTokenType.OREQ, JavaTokenType.OR);
    tokenMap.put(JavaTokenType.XOREQ, JavaTokenType.XOR);
    tokenMap.put(JavaTokenType.PERCEQ, JavaTokenType.PERC);
    tokenMap.put(JavaTokenType.LTLTEQ, JavaTokenType.LTLT);
    tokenMap.put(JavaTokenType.GTGTEQ, JavaTokenType.GTGT);
    tokenMap.put(JavaTokenType.GTGTGTEQ, JavaTokenType.GTGTGT);
  }

  static {
    s_binaryOperatorPrecedence.put(JavaTokenType.PLUS, ADDITIVE_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.MINUS, ADDITIVE_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.ASTERISK, MULTIPLICATIVE_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.DIV, MULTIPLICATIVE_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.PERC, MULTIPLICATIVE_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.ANDAND, AND_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.OROR, OR_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.AND, BINARY_AND_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.OR, BINARY_OR_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.XOR, BINARY_XOR_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.LTLT, SHIFT_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.GTGT, SHIFT_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.GTGTGT, SHIFT_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.GT, RELATIONAL_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.GE, RELATIONAL_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.LT, RELATIONAL_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.LE, RELATIONAL_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.EQEQ, EQUALITY_PRECEDENCE);
    s_binaryOperatorPrecedence.put(JavaTokenType.NE, EQUALITY_PRECEDENCE);
  }

  public static String getText(PsiExpression expression, int precedence) {
    if (getPrecedence(expression) >= precedence) {
      return '(' + expression.getText() + ')';
    }
    return expression.getText();
  }

  @Nullable
  public static PsiElement getParentSkipParentheses(PsiElement element) {
    PsiElement parent = element.getParent();
    while (parent instanceof PsiParenthesizedExpression || parent instanceof PsiTypeCastExpression) {
      parent = parent.getParent();
    }
    return parent;
  }

  @Contract("null -> null")
  public static PsiExpression stripParentheses(@Nullable PsiExpression expression) {
    while (expression instanceof PsiParenthesizedExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiParenthesizedExpression parenthesizedExpression = (PsiParenthesizedExpression) expression;
      expression = parenthesizedExpression.getExpression();
    }
    return expression;
  }

  public static boolean isCommutativeOperator(IElementType token) {
    return !(token.equals(JavaTokenType.MINUS) || token.equals(JavaTokenType.DIV) || token.equals(JavaTokenType.PERC) || token.equals(JavaTokenType.LTLT) || token.equals(JavaTokenType.GTGT) ||
        token.equals(JavaTokenType.GTGTGT));
  }

  public static boolean isAssociativeOperation(PsiPolyadicExpression expression) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
IElementType tokenType = expression.getOperationTokenType();
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiType type = expression.getType();
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiPrimitiveType primitiveType;
    if (type instanceof PsiClassType) {
      primitiveType = PsiPrimitiveType.getUnboxedType(type);
      if (primitiveType == null) {
        return false;
      }
    } else if (type instanceof PsiPrimitiveType) {
      primitiveType = (PsiPrimitiveType) type;
    } else {
      return false;
    }
    if (JavaTokenType.PLUS == tokenType || JavaTokenType.ASTERISK == tokenType) {
      return !PsiType.FLOAT.equals(primitiveType) && !PsiType.DOUBLE.equals(primitiveType);
    } else if (JavaTokenType.EQEQ == tokenType || JavaTokenType.NE == tokenType) {
      return PsiType.BOOLEAN.equals(primitiveType);
    } else if (JavaTokenType.AND == tokenType || JavaTokenType.OR == tokenType || JavaTokenType.XOR == tokenType) {
      return true;
    } else if (JavaTokenType.OROR == tokenType || JavaTokenType.ANDAND == tokenType) {
      return true;
    }
    return false;
  }

  public static int getPrecedence(PsiExpression expression) {
    if (expression instanceof PsiThisExpression || expression instanceof PsiLiteralExpression || expression instanceof PsiSuperExpression || expression instanceof PsiClassObjectAccessExpression
        || expression instanceof PsiArrayAccessExpression || expression instanceof PsiArrayInitializerExpression) {
      return LITERAL_PRECEDENCE;
    }
    if (expression instanceof PsiReferenceExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiReferenceExpression referenceExpression = (PsiReferenceExpression) expression;
      if (referenceExpression.getQualifier() != null) {
        return METHOD_CALL_PRECEDENCE;
      } else {
        return LITERAL_PRECEDENCE;
      }
    }
    if (expression instanceof PsiMethodCallExpression || expression instanceof PsiNewExpression) {
      return METHOD_CALL_PRECEDENCE;
    }
    if (expression instanceof PsiTypeCastExpression) {
      return TYPE_CAST_PRECEDENCE;
    }
    if (expression instanceof PsiPrefixExpression) {
      return PREFIX_PRECEDENCE;
    }
    if (expression instanceof PsiPostfixExpression) {
      return POSTFIX_PRECEDENCE;
    }
    if (expression instanceof PsiPolyadicExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiPolyadicExpression polyadicExpression = (PsiPolyadicExpression) expression;
      return getPrecedenceForOperator(polyadicExpression.getOperationTokenType());
    }
    if (expression instanceof PsiInstanceOfExpression) {
      return RELATIONAL_PRECEDENCE;
    }
    if (expression instanceof PsiConditionalExpression) {
      return CONDITIONAL_PRECEDENCE;
    }
    if (expression instanceof PsiAssignmentExpression) {
      return ASSIGNMENT_PRECEDENCE;
    }
    if (expression instanceof PsiParenthesizedExpression) {
      return PARENTHESIZED_PRECEDENCE;
    }
    return -1;
  }

  public static int getPrecedenceForOperator(IElementType operator) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Integer precedence = s_binaryOperatorPrecedence.get(operator);
    if (precedence == null) {
      throw new IllegalArgumentException("unknown operator: " + operator);
    }
    return precedence.intValue();
  }

  public static void removeParentheses(PsiExpression expression, boolean ignoreClarifyingParentheses) {
    if (expression instanceof PsiMethodCallExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiMethodCallExpression methodCall = (PsiMethodCallExpression) expression;
      removeParensFromMethodCallExpression(methodCall, ignoreClarifyingParentheses);
    }
    if (expression instanceof PsiReferenceExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiReferenceExpression referenceExpression = (PsiReferenceExpression) expression;
      removeParensFromReferenceExpression(referenceExpression, ignoreClarifyingParentheses);
    }
    if (expression instanceof PsiNewExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiNewExpression newExpression = (PsiNewExpression) expression;
      removeParensFromNewExpression(newExpression, ignoreClarifyingParentheses);
    }
    if (expression instanceof PsiAssignmentExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiAssignmentExpression assignmentExpression = (PsiAssignmentExpression) expression;
      removeParensFromAssignmentExpression(assignmentExpression, ignoreClarifyingParentheses);
    }
    if (expression instanceof PsiArrayInitializerExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiArrayInitializerExpression arrayInitializerExpression = (PsiArrayInitializerExpression) expression;
      removeParensFromArrayInitializerExpression(arrayInitializerExpression, ignoreClarifyingParentheses);
    }
    if (expression instanceof PsiTypeCastExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiTypeCastExpression typeCastExpression = (PsiTypeCastExpression) expression;
      removeParensFromTypeCastExpression(typeCastExpression, ignoreClarifyingParentheses);
    }
    if (expression instanceof PsiArrayAccessExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiArrayAccessExpression arrayAccessExpression = (PsiArrayAccessExpression) expression;
      removeParensFromArrayAccessExpression(arrayAccessExpression, ignoreClarifyingParentheses);
    }
    if (expression instanceof PsiPrefixExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiPrefixExpression prefixExpression = (PsiPrefixExpression) expression;
      removeParensFromPrefixExpression(prefixExpression, ignoreClarifyingParentheses);
    }
    if (expression instanceof PsiPostfixExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiPostfixExpression postfixExpression = (PsiPostfixExpression) expression;
      removeParensFromPostfixExpression(postfixExpression, ignoreClarifyingParentheses);
    }
    if (expression instanceof PsiPolyadicExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiPolyadicExpression polyadicExpression = (PsiPolyadicExpression) expression;
      removeParensFromPolyadicExpression(polyadicExpression, ignoreClarifyingParentheses);
    }
    if (expression instanceof PsiInstanceOfExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiInstanceOfExpression instanceofExpression = (PsiInstanceOfExpression) expression;
      removeParensFromInstanceOfExpression(instanceofExpression, ignoreClarifyingParentheses);
    }
    if (expression instanceof PsiConditionalExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiConditionalExpression conditionalExpression = (PsiConditionalExpression) expression;
      removeParensFromConditionalExpression(conditionalExpression, ignoreClarifyingParentheses);
    }
    if (expression instanceof PsiParenthesizedExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiParenthesizedExpression parenthesizedExpression = (PsiParenthesizedExpression) expression;
      removeParensFromParenthesizedExpression(parenthesizedExpression, ignoreClarifyingParentheses);
    }
  }

  private static void removeParensFromReferenceExpression(PsiReferenceExpression referenceExpression, boolean ignoreClarifyingParentheses) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression qualifier = referenceExpression.getQualifierExpression();
    if (qualifier != null) {
      removeParentheses(qualifier, ignoreClarifyingParentheses);
    }
  }

  private static void removeParensFromParenthesizedExpression(PsiParenthesizedExpression parenthesizedExpression, boolean ignoreClarifyingParentheses) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression body = parenthesizedExpression.getExpression();
    if (body == null) {
      parenthesizedExpression.delete();
      return;
    }
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiElement parent = parenthesizedExpression.getParent();
    if (!(parent instanceof PsiExpression) || parent instanceof PsiParenthesizedExpression || parent instanceof PsiArrayInitializerExpression || parent instanceof PsiLambdaExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression newExpression = (PsiExpression) parenthesizedExpression.replace(body);
      removeParentheses(newExpression, ignoreClarifyingParentheses);
      return;
    } else if (parent instanceof PsiArrayAccessExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiArrayAccessExpression arrayAccessExpression = (PsiArrayAccessExpression) parent;
      if (parenthesizedExpression == arrayAccessExpression.getIndexExpression()) {
        // use addAfter() + delete() instead of replace() to
        // workaround automatic insertion of parentheses by psi
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression newExpression = (PsiExpression) parent.addAfter(body, parenthesizedExpression);
        parenthesizedExpression.delete();
        removeParentheses(newExpression, ignoreClarifyingParentheses);
        return;
      }
    }
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression parentExpression = (PsiExpression) parent;
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
int parentPrecedence = getPrecedence(parentExpression);
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
int childPrecedence = getPrecedence(body);
    if (parentPrecedence < childPrecedence) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiElement bodyParent = body.getParent();
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiParenthesizedExpression newParenthesizedExpression = (PsiParenthesizedExpression) parenthesizedExpression.replace(bodyParent);
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression expression = newParenthesizedExpression.getExpression();
      if (expression != null) {
        removeParentheses(expression, ignoreClarifyingParentheses);
      }
    } else if (parentPrecedence == childPrecedence) {
      if (parentExpression instanceof PsiPolyadicExpression && body instanceof PsiPolyadicExpression) {
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiPolyadicExpression parentPolyadicExpression = (PsiPolyadicExpression) parentExpression;
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
IElementType parentOperator = parentPolyadicExpression.getOperationTokenType();
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiPolyadicExpression bodyPolyadicExpression = (PsiPolyadicExpression) body;
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
IElementType bodyOperator = bodyPolyadicExpression.getOperationTokenType();
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiType parentType = parentPolyadicExpression.getType();
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiType bodyType = body.getType();
        if (parentType != null && parentType.equals(bodyType) && parentOperator.equals(bodyOperator)) {
          //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression[] parentOperands = parentPolyadicExpression.getOperands();
          if (PsiTreeUtil.isAncestor(parentOperands[0], body, true) || isCommutativeOperator(bodyOperator)) {
            // use addAfter() + delete() instead of replace() to
            // workaround automatic insertion of parentheses by psi
            //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression newExpression = (PsiExpression) parent.addAfter(body, parenthesizedExpression);
            parenthesizedExpression.delete();
            removeParentheses(newExpression, ignoreClarifyingParentheses);
            return;
          }
        }
        if (ignoreClarifyingParentheses) {
          if (parentOperator.equals(bodyOperator)) {
            removeParentheses(body, ignoreClarifyingParentheses);
          }
        } else {
          //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression newExpression = (PsiExpression) parenthesizedExpression.replace(body);
          removeParentheses(newExpression, ignoreClarifyingParentheses);
        }
      } else {
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression newExpression = (PsiExpression) parenthesizedExpression.replace(body);
        removeParentheses(newExpression, ignoreClarifyingParentheses);
      }
    } else {
      if (ignoreClarifyingParentheses && parent instanceof PsiPolyadicExpression && (body instanceof PsiPolyadicExpression || body instanceof PsiInstanceOfExpression)) {
        removeParentheses(body, ignoreClarifyingParentheses);
      } else {
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression newExpression = (PsiExpression) parenthesizedExpression.replace(body);
        removeParentheses(newExpression, ignoreClarifyingParentheses);
      }
    }
  }

  private static void removeParensFromConditionalExpression(PsiConditionalExpression conditionalExpression, boolean ignoreClarifyingParentheses) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression condition = conditionalExpression.getCondition();
    removeParentheses(condition, ignoreClarifyingParentheses);
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression thenBranch = conditionalExpression.getThenExpression();
    if (thenBranch != null) {
      removeParentheses(thenBranch, ignoreClarifyingParentheses);
    }
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression elseBranch = conditionalExpression.getElseExpression();
    if (elseBranch != null) {
      removeParentheses(elseBranch, ignoreClarifyingParentheses);
    }
  }

  private static void removeParensFromInstanceOfExpression(PsiInstanceOfExpression instanceofExpression, boolean ignoreClarifyingParentheses) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression operand = instanceofExpression.getOperand();
    removeParentheses(operand, ignoreClarifyingParentheses);
  }

  private static void removeParensFromPolyadicExpression(PsiPolyadicExpression polyadicExpression, boolean ignoreClarifyingParentheses) {
    for (PsiExpression operand : polyadicExpression.getOperands()) {
      removeParentheses(operand, ignoreClarifyingParentheses);
    }
  }

  private static void removeParensFromPostfixExpression(PsiPostfixExpression postfixExpression, boolean ignoreClarifyingParentheses) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression operand = postfixExpression.getOperand();
    removeParentheses(operand, ignoreClarifyingParentheses);
  }

  private static void removeParensFromPrefixExpression(PsiPrefixExpression prefixExpression, boolean ignoreClarifyingParentheses) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression operand = prefixExpression.getOperand();
    if (operand != null) {
      removeParentheses(operand, ignoreClarifyingParentheses);
    }
  }

  private static void removeParensFromArrayAccessExpression(PsiArrayAccessExpression arrayAccessExpression, boolean ignoreClarifyingParentheses) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression arrayExpression = arrayAccessExpression.getArrayExpression();
    removeParentheses(arrayExpression, ignoreClarifyingParentheses);
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression indexExpression = arrayAccessExpression.getIndexExpression();
    if (indexExpression != null) {
      removeParentheses(indexExpression, ignoreClarifyingParentheses);
    }
  }

  private static void removeParensFromTypeCastExpression(PsiTypeCastExpression typeCastExpression, boolean ignoreClarifyingParentheses) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression operand = typeCastExpression.getOperand();
    if (operand != null) {
      removeParentheses(operand, ignoreClarifyingParentheses);
    }
  }

  private static void removeParensFromArrayInitializerExpression(PsiArrayInitializerExpression arrayInitializerExpression, boolean ignoreClarifyingParentheses) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression[] initializers = arrayInitializerExpression.getInitializers();
    for ( PsiExpression initializer : initializers) {
      removeParentheses(initializer, ignoreClarifyingParentheses);
    }
  }

  private static void removeParensFromAssignmentExpression(PsiAssignmentExpression assignment, boolean ignoreClarifyingParentheses) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression lhs = assignment.getLExpression();
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression rhs = assignment.getRExpression();
    removeParentheses(lhs, ignoreClarifyingParentheses);
    if (rhs != null) {
      removeParentheses(rhs, ignoreClarifyingParentheses);
    }
  }

  private static void removeParensFromNewExpression(PsiNewExpression newExpression, boolean ignoreClarifyingParentheses) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression[] dimensions = newExpression.getArrayDimensions();
    for (PsiExpression dimension : dimensions) {
      removeParentheses(dimension, ignoreClarifyingParentheses);
    }
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression qualifier = newExpression.getQualifier();
    if (qualifier != null) {
      removeParentheses(qualifier, ignoreClarifyingParentheses);
    }
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression arrayInitializer = newExpression.getArrayInitializer();
    if (arrayInitializer != null) {
      removeParentheses(arrayInitializer, ignoreClarifyingParentheses);
    }
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpressionList argumentList = newExpression.getArgumentList();
    if (argumentList != null) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression[] arguments = argumentList.getExpressions();
      for (PsiExpression argument : arguments) {
        removeParentheses(argument, ignoreClarifyingParentheses);
      }
    }
  }

  private static void removeParensFromMethodCallExpression(PsiMethodCallExpression methodCallExpression, boolean ignoreClarifyingParentheses) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiReferenceExpression target = methodCallExpression.getMethodExpression();
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpressionList argumentList = methodCallExpression.getArgumentList();
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression[] arguments = argumentList.getExpressions();
    removeParentheses(target, ignoreClarifyingParentheses);
    for ( PsiExpression argument : arguments) {
      removeParentheses(argument, ignoreClarifyingParentheses);
    }
  }

  public static boolean areParenthesesNeeded(PsiParenthesizedExpression expression, boolean ignoreClarifyingParentheses) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiElement parent = expression.getParent();
    if (parent instanceof PsiLambdaExpression) {
      return false;
    }
    if (!(parent instanceof PsiExpression)) {
      return false;
    }
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression child = expression.getExpression();
    if (child == null) {
      return true;
    }
    if (parent instanceof PsiArrayAccessExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiArrayAccessExpression arrayAccessExpression = (PsiArrayAccessExpression) parent;
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpression indexExpression = arrayAccessExpression.getIndexExpression();
      if (expression == indexExpression) {
        return false;
      }
    }
    return areParenthesesNeeded(child, (PsiExpression) parent, ignoreClarifyingParentheses);
  }

  public static boolean areParenthesesNeeded(PsiExpression expression, PsiExpression parentExpression, boolean ignoreClarifyingParentheses) {
    if (parentExpression instanceof PsiParenthesizedExpression || parentExpression instanceof PsiArrayInitializerExpression) {
      return false;
    }
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
int parentPrecedence = getPrecedence(parentExpression);
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
int childPrecedence = getPrecedence(expression);
    if (parentPrecedence > childPrecedence) {
      if (ignoreClarifyingParentheses) {
        if (expression instanceof PsiPolyadicExpression) {
          if (parentExpression instanceof PsiPolyadicExpression || parentExpression instanceof PsiConditionalExpression || parentExpression instanceof PsiInstanceOfExpression) {
            return true;
          }
        } else if (expression instanceof PsiInstanceOfExpression) {
          return true;
        }
      }
      return false;
    }
    if (parentExpression instanceof PsiPolyadicExpression && expression instanceof PsiPolyadicExpression) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiPolyadicExpression parentPolyadicExpression = (PsiPolyadicExpression) parentExpression;
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiType parentType = parentPolyadicExpression.getType();
      if (parentType == null) {
        return true;
      }
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiPolyadicExpression childPolyadicExpression = (PsiPolyadicExpression) expression;
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiType childType = childPolyadicExpression.getType();
      if (!parentType.equals(childType)) {
        return true;
      }
      if (childType.equalsToText(CommonClassNames.JAVA_LANG_STRING) && !PsiTreeUtil.isAncestor(parentPolyadicExpression.getOperands()[0], childPolyadicExpression, true)) {
        PsiExpression[] operands = childPolyadicExpression.getOperands();
        for (PsiExpression operand : operands) {
          if (!childType.equals(operand.getType())) {
            return true;
          }
        }
      } else if (childType.equals(PsiType.BOOLEAN)) {
        PsiExpression[] operands = childPolyadicExpression.getOperands();
        for (PsiExpression operand : operands) {
          if (!PsiType.BOOLEAN.equals(operand.getType())) {
            return true;
          }
        }
      }
      IElementType parentOperator = parentPolyadicExpression.getOperationTokenType();
      IElementType childOperator = childPolyadicExpression.getOperationTokenType();
      if (ignoreClarifyingParentheses) {
        if (!childOperator.equals(parentOperator)) {
          return true;
        }
      }
      PsiExpression[] parentOperands = parentPolyadicExpression.getOperands();
      if (!PsiTreeUtil.isAncestor(parentOperands[0], expression, false)) {
        if (!isAssociativeOperation(parentPolyadicExpression) || JavaTokenType.DIV == childOperator || JavaTokenType.PERC == childOperator) {
          return true;
        }
      }
    } else if (parentExpression instanceof PsiConditionalExpression && expression instanceof PsiConditionalExpression) {
      PsiConditionalExpression conditionalExpression = (PsiConditionalExpression) parentExpression;
      PsiExpression condition = conditionalExpression.getCondition();
      return PsiTreeUtil.isAncestor(condition, expression, true);
    }
    return parentPrecedence < childPrecedence;
  }

  public static boolean areParenthesesNeeded(PsiJavaToken sign, PsiExpression rhs) {
    if (rhs instanceof PsiPolyadicExpression) {
      PsiPolyadicExpression binaryExpression = (PsiPolyadicExpression) rhs;
      int precedence1 = getPrecedenceForOperator(binaryExpression.getOperationTokenType());
      IElementType signTokenType = sign.getTokenType();
      IElementType newOperatorToken = tokenMap.get(signTokenType);
      int precedence2 = getPrecedenceForOperator(newOperatorToken);
      return precedence1 >= precedence2 || !isCommutativeOperator(newOperatorToken);
    } else {
      return rhs instanceof PsiConditionalExpression;
    }
  }
}
