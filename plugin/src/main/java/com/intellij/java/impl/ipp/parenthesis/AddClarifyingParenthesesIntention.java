/*
 * Copyright 2006-2012 Bas Leijdekkers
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
package com.intellij.java.impl.ipp.parenthesis;

import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.component.ProcessCanceledException;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.ast.IElementType;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiWhiteSpace;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;

import java.util.List;

@ExtensionImpl
public class AddClarifyingParenthesesIntention extends Intention {
    @Override
    public String getId() {
        return "java.AddClarifyingParenthesesIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupOther()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.addClarifyingParenthesesDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.addClarifyingParenthesesBefore(),
            JavaIntentionLocalize.addClarifyingParenthesesAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.addClarifyingParenthesesIntentionName();
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new AddClarifyingParenthesesPredicate();
    }

    @Override
    protected void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiExpression expression = getTopLevelExpression(element);
        if (expression == null) {
            return;
        }
        StringBuilder newExpression = createReplacementText(expression, new StringBuilder());
        PsiElement parent = expression.getParent();
        if (parent instanceof PsiConditionalExpression) {
            PsiConditionalExpression conditionalExpression = (PsiConditionalExpression) parent;
            PsiExpression condition = conditionalExpression.getCondition();
            if (expression == condition) {
                replaceExpression('(' + newExpression.toString() + ')', expression);
                return;
            }
        }
        replaceExpression(newExpression.toString(), expression);
    }

    @Nullable
    private static PsiExpression getTopLevelExpression(PsiElement element) {
        if (!(element instanceof PsiExpression)) {
            return null;
        }
        PsiExpression result = (PsiExpression) element;
        PsiElement parent = result.getParent();
        while (parent instanceof PsiPolyadicExpression || parent instanceof PsiParenthesizedExpression) {
            result = (PsiExpression) parent;
            parent = result.getParent();
        }
        return result;
    }

    private static StringBuilder createReplacementText(@Nullable PsiExpression expression, StringBuilder out) {
        if (expression instanceof PsiPolyadicExpression) {
            PsiPolyadicExpression polyadicExpression = (PsiPolyadicExpression) expression;
            IElementType tokenType = polyadicExpression.getOperationTokenType();
            PsiElement parent = expression.getParent();
            if (parent instanceof PsiPolyadicExpression) {
                PsiPolyadicExpression parentPolyadicExpression = (PsiPolyadicExpression) parent;
                IElementType parentOperationSign = parentPolyadicExpression.getOperationTokenType();
                boolean parentheses = !tokenType.equals(parentOperationSign);
                appendText(polyadicExpression, parentheses, out);
            }
            else {
                boolean parentheses = parent instanceof PsiConditionalExpression || parent instanceof PsiInstanceOfExpression;
                appendText(polyadicExpression, parentheses, out);
            }
        }
        else if (expression instanceof PsiParenthesizedExpression) {
            PsiParenthesizedExpression parenthesizedExpression = (PsiParenthesizedExpression) expression;
            PsiExpression unwrappedExpression = parenthesizedExpression.getExpression();
            PsiElement parent = expression.getParent();
            if (!(parent instanceof PsiParenthesizedExpression)) {
                out.append('(');
                createReplacementText(unwrappedExpression, out);
                out.append(')');
            }
            else {
                createReplacementText(unwrappedExpression, out);
            }
        }
        else if (expression instanceof PsiInstanceOfExpression) {
            PsiInstanceOfExpression instanceofExpression = (PsiInstanceOfExpression) expression;
            PsiElement parent = expression.getParent();
            boolean parentheses = mightBeConfusingExpression(parent);
            appendText(instanceofExpression, parentheses, out);
        }
        else if (expression instanceof PsiConditionalExpression) {
            PsiConditionalExpression conditionalExpression = (PsiConditionalExpression) expression;
            PsiElement parent = expression.getParent();
            boolean parentheses = mightBeConfusingExpression(parent);
            appendText(conditionalExpression, parentheses, out);
        }
        else if (expression instanceof PsiAssignmentExpression) {
            PsiAssignmentExpression assignmentExpression = (PsiAssignmentExpression) expression;
            PsiElement parent = expression.getParent();
            boolean parentheses = mightBeConfusingExpression(parent) && !isSimpleAssignment(assignmentExpression, parent);
            appendText(assignmentExpression, parentheses, out);
        }
        else if (expression != null) {
            out.append(expression.getText());
        }
        return out;
    }

    static boolean mightBeConfusingExpression(@Nullable PsiElement element) {
        return element instanceof PsiPolyadicExpression || element instanceof PsiConditionalExpression ||
            element instanceof PsiInstanceOfExpression || element instanceof PsiAssignmentExpression;
    }

    private static boolean isSimpleAssignment(PsiAssignmentExpression assignmentExpression, PsiElement parent) {
        if (!(parent instanceof PsiAssignmentExpression)) {
            return false;
        }
        PsiAssignmentExpression parentAssignmentExpression = (PsiAssignmentExpression) parent;
        IElementType parentTokenType = parentAssignmentExpression.getOperationTokenType();
        IElementType tokenType = assignmentExpression.getOperationTokenType();
        return parentTokenType.equals(tokenType);
    }

    private static void appendText(PsiAssignmentExpression assignmentExpression, boolean parentheses, StringBuilder out) {
        if (parentheses) {
            out.append('(');
        }
        PsiExpression lhs = assignmentExpression.getLExpression();
        out.append(lhs.getText());
        PsiJavaToken sign = assignmentExpression.getOperationSign();
        out.append(sign.getText());
        PsiExpression rhs = assignmentExpression.getRExpression();
        createReplacementText(rhs, out);
        if (parentheses) {
            out.append(')');
        }
    }

    private static void appendText(PsiInstanceOfExpression instanceofExpression, boolean parentheses, StringBuilder out) {
        if (parentheses) {
            out.append('(');
        }
        PsiExpression operand = instanceofExpression.getOperand();
        createReplacementText(operand, out);
        out.append(" instanceof ");
        PsiTypeElement checkType = instanceofExpression.getCheckType();
        if (checkType != null) {
            out.append(checkType.getText());
        }
        if (parentheses) {
            out.append(')');
        }
    }

    private static void appendText(PsiConditionalExpression conditionalExpression, boolean parentheses, StringBuilder out) {
        if (parentheses) {
            out.append('(');
        }
        PsiExpression condition = conditionalExpression.getCondition();
        createReplacementText(condition, out);
        out.append('?');
        PsiExpression thenExpression = conditionalExpression.getThenExpression();
        createReplacementText(thenExpression, out);
        out.append(':');
        PsiExpression elseExpression = conditionalExpression.getElseExpression();
        createReplacementText(elseExpression, out);
        if (parentheses) {
            out.append(')');
        }
    }

    private static void appendText(PsiPolyadicExpression polyadicExpression, boolean parentheses, StringBuilder out) {
        if (parentheses) {
            out.append('(');
        }
        PsiExpression[] operands = polyadicExpression.getOperands();
        for (PsiExpression operand : operands) {
            if (operand == null) {
                continue;
            }
            if (PsiType.VOID.equals(operand.getType())) {
                throw new ProcessCanceledException();
            }
            if (operands.length == 1) {
                createReplacementText(operand, out);
            }
            PsiJavaToken token = polyadicExpression.getTokenBeforeOperand(operand);
            if (token != null) {
                PsiElement beforeToken = token.getPrevSibling();
                if (beforeToken instanceof PsiWhiteSpace) {
                    out.append(beforeToken.getText());
                }
                out.append(token.getText());
                PsiElement afterToken = token.getNextSibling();
                if (afterToken instanceof PsiWhiteSpace) {
                    out.append(afterToken.getText());
                }
            }
            if (operands.length != 1) {
                createReplacementText(operand, out);
            }
        }
        if (parentheses) {
            out.append(')');
        }
    }
}