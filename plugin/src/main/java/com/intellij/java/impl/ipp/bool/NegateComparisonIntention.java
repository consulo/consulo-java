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
import com.intellij.java.language.psi.PsiBinaryExpression;
import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiJavaToken;
import com.siyeh.ig.psiutils.ComparisonUtils;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;

import java.util.List;

@ExtensionImpl
public class NegateComparisonIntention extends MutablyNamedIntention {
    @Override
    public String getId() {
        return "java.NegateComparisonIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupBoolean()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.negateComparisonDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.negateComparisonBefore(),
            JavaIntentionLocalize.negateComparisonAfter()
        ));
    }

    @Override
    public LocalizeValue getTextForElement(PsiElement element) {
        String operatorText = "";
        String negatedOperatorText = "";
        PsiBinaryExpression exp = (PsiBinaryExpression) element;
        if (exp != null) {
            PsiJavaToken sign = exp.getOperationSign();
            operatorText = sign.getText();
            negatedOperatorText =
                ComparisonUtils.getNegatedComparison(sign.getTokenType());
        }
        if (operatorText.equals(negatedOperatorText)) {
            return IntentionPowerPackLocalize.negateComparisonIntentionName(operatorText);
        }
        else {
            return IntentionPowerPackLocalize.negateComparisonIntentionName1(operatorText, negatedOperatorText);
        }
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.negateComparisonIntentionFamilyName();
    }

    @Override
    public PsiElementPredicate getElementPredicate() {
        return new ComparisonPredicate();
    }

    @Override
    public void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiBinaryExpression expression =
            (PsiBinaryExpression) element;
        PsiExpression lhs = expression.getLOperand();
        PsiExpression rhs = expression.getROperand();
        String negatedOperator =
            ComparisonUtils.getNegatedComparison(expression.getOperationTokenType());
        String lhsText = lhs.getText();
        assert rhs != null;
        String rhsText = rhs.getText();
        replaceExpressionWithNegatedExpressionString(lhsText +
            negatedOperator + rhsText, expression);
    }
}