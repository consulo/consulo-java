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
import com.intellij.java.language.psi.JavaTokenType;
import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiJavaToken;
import com.intellij.java.language.psi.PsiPolyadicExpression;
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
public class FlipConjunctionIntention extends MutablyNamedIntention {
    @Override
    public String getId() {
        return "java.FlipConjunctionIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupBoolean()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.flipConjunctionDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.flipConjunctionBefore(),
            JavaIntentionLocalize.flipConjunctionAfter()
        ));
    }

    @Override
    protected LocalizeValue getTextForElement(PsiElement element) {
        PsiPolyadicExpression binaryExpression =
            (PsiPolyadicExpression) element;
        PsiExpression op = binaryExpression.getOperands()[1];
        PsiJavaToken sign = binaryExpression.getTokenBeforeOperand(op);
        return IntentionPowerPackLocalize.flipSmthIntentionName(sign.getText());
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.flipConjunctionIntentionFamilyName();
    }

    @Override
    public PsiElementPredicate getElementPredicate() {
        return new ConjunctionPredicate();
    }

    @Override
    public void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiExpression exp = (PsiExpression) element;
        PsiPolyadicExpression binaryExpression = (PsiPolyadicExpression) exp;
        IElementType conjunctionType = binaryExpression.getOperationTokenType();
        PsiElement parent = exp.getParent();
        while (isConjunctionExpression(parent, conjunctionType)) {
            exp = (PsiExpression) parent;
            assert exp != null;
            parent = exp.getParent();
        }
        String newExpression = flipExpression(exp, conjunctionType);
        replaceExpression(newExpression, exp);
    }

    private static String flipExpression(PsiExpression expression,
                                         IElementType conjunctionType) {
        if (!isConjunctionExpression(expression, conjunctionType)) {
            return expression.getText();
        }
        PsiPolyadicExpression andExpression =
            (PsiPolyadicExpression) expression;
        String conjunctionSign;
        if (conjunctionType.equals(JavaTokenType.ANDAND)) {
            conjunctionSign = "&&";
        }
        else {
            conjunctionSign = "||";
        }
        String r = null;
        PsiExpression[] operands = andExpression.getOperands();
        for (int i = operands.length - 1; i >= 0; i--) {
            PsiExpression op = operands[i];
            String flip = flipExpression(op, conjunctionType);
            r = r == null ? flip : r + ' ' + conjunctionSign + ' ' + flip;
        }
        return r;
    }

    private static boolean isConjunctionExpression(
        PsiElement element, IElementType conjunctionType) {
        if (!(element instanceof PsiPolyadicExpression)) {
            return false;
        }
        PsiPolyadicExpression binaryExpression =
            (PsiPolyadicExpression) element;
        IElementType tokenType = binaryExpression.getOperationTokenType();
        return tokenType.equals(conjunctionType);
    }
}
