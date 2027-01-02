/*
 * Copyright 2003-2006 Dave Griffith, Bas Leijdekkers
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
package com.intellij.java.impl.ipp.bool;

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
public class RemoveBooleanEqualityIntention extends MutablyNamedIntention {
    @Override
    public String getId() {
        return "java.RemoveBooleanEqualityIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupBoolean()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.removeBooleanEqualityDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.removeBooleanEqualityBefore(),
            JavaIntentionLocalize.removeBooleanEqualityAfter()
        ));
    }

    @Override
    protected LocalizeValue getTextForElement(PsiElement element) {
        PsiBinaryExpression binaryExpression =
            (PsiBinaryExpression) element;
        PsiJavaToken sign = binaryExpression.getOperationSign();
        return IntentionPowerPackLocalize.removeBooleanEqualityIntentionName(sign.getText());
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.removeBooleanEqualityIntentionFamilyName();
    }

    @Override
    public PsiElementPredicate getElementPredicate() {
        return new BooleanLiteralEqualityPredicate();
    }

    @Override
    public void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiBinaryExpression exp =
            (PsiBinaryExpression) element;
        assert exp != null;
        IElementType tokenType = exp.getOperationTokenType();
        boolean isEquals = JavaTokenType.EQEQ.equals(tokenType);
        PsiExpression lhs = exp.getLOperand();
        String lhsText = lhs.getText();
        PsiExpression rhs = exp.getROperand();
        assert rhs != null;
        String rhsText = rhs.getText();
        if (PsiKeyword.TRUE.equals(lhsText)) {
            if (isEquals) {
                replaceExpression(rhsText, exp);
            }
            else {
                replaceExpressionWithNegatedExpression(rhs, exp);
            }
        }
        else if (PsiKeyword.FALSE.equals(lhsText)) {
            if (isEquals) {
                replaceExpressionWithNegatedExpression(rhs, exp);
            }
            else {
                replaceExpression(rhsText, exp);
            }
        }
        else if (PsiKeyword.TRUE.equals(rhsText)) {
            if (isEquals) {
                replaceExpression(lhsText, exp);
            }
            else {
                replaceExpressionWithNegatedExpression(lhs, exp);
            }
        }
        else {
            if (isEquals) {
                replaceExpressionWithNegatedExpression(lhs, exp);
            }
            else {
                replaceExpression(lhsText, exp);
            }
        }
    }
}