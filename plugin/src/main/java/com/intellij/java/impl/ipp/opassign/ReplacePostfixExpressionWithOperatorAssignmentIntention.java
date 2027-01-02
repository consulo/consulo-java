/*
 * Copyright 2009 Bas Leijdekkers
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
package com.intellij.java.impl.ipp.opassign;

import com.intellij.java.impl.ipp.base.MutablyNamedIntention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.JavaTokenType;
import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiJavaToken;
import com.intellij.java.language.psi.PsiPostfixExpression;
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
public class ReplacePostfixExpressionWithOperatorAssignmentIntention
    extends MutablyNamedIntention {
    @Override
    public String getId() {
        return "java.ReplacePostfixExpressionWithOperatorAssignmentIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupOther()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.replacePostfixExpressionWithOperatorAssignmentDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.replacePostfixExpressionWithOperatorAssignmentBefore(),
            JavaIntentionLocalize.replacePostfixExpressionWithOperatorAssignmentAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.replacePostfixExpressionWithOperatorAssignmentIntentionFamilyName();
    }

    @Override
    protected LocalizeValue getTextForElement(PsiElement element) {
        PsiPostfixExpression postfixExpression =
            (PsiPostfixExpression) element;
        PsiJavaToken sign = postfixExpression.getOperationSign();
        IElementType tokenType = sign.getTokenType();
        String replacementText;
        if (JavaTokenType.PLUSPLUS.equals(tokenType)) {
            replacementText = "+=";
        }
        else {
            replacementText = "-=";
        }
        String signText = sign.getText();
        return IntentionPowerPackLocalize.replaceSomeOperatorWithOtherIntentionName(signText, replacementText);
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new ReplacePostfixExpressionWithOperatorAssignmentPredicate();
    }

    @Override
    protected void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiPostfixExpression postfixExpression =
            (PsiPostfixExpression) element;
        PsiExpression operand = postfixExpression.getOperand();
        String operandText = operand.getText();
        IElementType tokenType =
            postfixExpression.getOperationTokenType();
        if (JavaTokenType.PLUSPLUS.equals(tokenType)) {
            replaceExpression(operandText + "+=1", postfixExpression);
        }
        else if (JavaTokenType.MINUSMINUS.equals(tokenType)) {
            replaceExpression(operandText + "-=1", postfixExpression);
        }
    }
}