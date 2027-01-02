/*
 * Copyright 2003-2005 Dave Griffith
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
package com.intellij.java.impl.ipp.shift;

import com.intellij.java.analysis.codeInspection.ParenthesesUtils;
import com.intellij.java.impl.ipp.base.MutablyNamedIntention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.ast.IElementType;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;

import java.util.List;

@ExtensionImpl
public class ReplaceMultiplyWithShiftIntention extends MutablyNamedIntention {
    @Override
    public String getId() {
        return "java.ReplaceMultiplyWithShiftIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupShiftOperation()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.replaceMultiplyWithShiftDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.replaceMultiplyWithShiftBefore(),
            JavaIntentionLocalize.replaceMultiplyWithShiftAfter()
        ));
    }

    @Override
    protected LocalizeValue getTextForElement(PsiElement element) {
        if (element instanceof PsiBinaryExpression) {
            PsiBinaryExpression exp = (PsiBinaryExpression) element;
            PsiJavaToken sign = exp.getOperationSign();
            IElementType tokenType = sign.getTokenType();
            String operatorString;
            if (tokenType.equals(JavaTokenType.ASTERISK)) {
                operatorString = "<<";
            }
            else {
                operatorString = ">>";
            }
            return IntentionPowerPackLocalize.replaceSomeOperatorWithOtherIntentionName(sign.getText(), operatorString);
        }
        else {
            PsiAssignmentExpression exp =
                (PsiAssignmentExpression) element;
            PsiJavaToken sign = exp.getOperationSign();
            IElementType tokenType = sign.getTokenType();
            String assignString;
            if (tokenType.equals(JavaTokenType.ASTERISKEQ)) {
                assignString = "<<=";
            }
            else {
                assignString = ">>=";
            }
            return IntentionPowerPackLocalize.replaceSomeOperatorWithOtherIntentionName(sign.getText(), assignString);
        }
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.replaceMultiplyWithShiftIntentionFamilyName();
    }

    @Override
    public PsiElementPredicate getElementPredicate() {
        return new MultiplyByPowerOfTwoPredicate();
    }

    @Override
    public void processIntention(PsiElement element)
        throws IncorrectOperationException {
        if (element instanceof PsiBinaryExpression) {
            replaceMultiplyOrDivideWithShift((PsiBinaryExpression) element);
        }
        else {
            replaceMultiplyOrDivideAssignWithShiftAssign(
                (PsiAssignmentExpression) element);
        }
    }

    private static void replaceMultiplyOrDivideAssignWithShiftAssign(
        PsiAssignmentExpression expression)
        throws IncorrectOperationException {
        PsiExpression lhs = expression.getLExpression();
        PsiExpression rhs = expression.getRExpression();
        IElementType tokenType = expression.getOperationTokenType();
        String assignString;
        if (tokenType.equals(JavaTokenType.ASTERISKEQ)) {
            assignString = "<<=";
        }
        else {
            assignString = ">>=";
        }
        String expString =
            lhs.getText() + assignString + ShiftUtils.getLogBase2(rhs);
        replaceExpression(expString, expression);
    }

    private static void replaceMultiplyOrDivideWithShift(
        PsiBinaryExpression expression)
        throws IncorrectOperationException {
        PsiExpression lhs = expression.getLOperand();
        PsiExpression rhs = expression.getROperand();
        IElementType tokenType = expression.getOperationTokenType();
        String operatorString;
        if (tokenType.equals(JavaTokenType.ASTERISK)) {
            operatorString = "<<";
        }
        else {
            operatorString = ">>";
        }
        String lhsText;
        if (ParenthesesUtils.getPrecedence(lhs) >
            ParenthesesUtils.SHIFT_PRECEDENCE) {
            lhsText = '(' + lhs.getText() + ')';
        }
        else {
            lhsText = lhs.getText();
        }
        String expString =
            lhsText + operatorString + ShiftUtils.getLogBase2(rhs);
        PsiElement parent = expression.getParent();
        if (parent instanceof PsiExpression) {
            if (!(parent instanceof PsiParenthesizedExpression) &&
                ParenthesesUtils.getPrecedence((PsiExpression) parent) <
                    ParenthesesUtils.SHIFT_PRECEDENCE) {
                expString = '(' + expString + ')';
            }
        }
        replaceExpression(expString, expression);
    }
}