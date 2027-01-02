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
package com.intellij.java.impl.ipp.commutative;

import com.intellij.java.analysis.codeInspection.ParenthesesUtils;
import com.intellij.java.impl.ipp.base.MutablyNamedIntention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiExpressionList;
import com.intellij.java.language.psi.PsiMethodCallExpression;
import com.intellij.java.language.psi.PsiReferenceExpression;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;

import java.util.List;

@ExtensionImpl
public class FlipCommutativeMethodCallIntention extends MutablyNamedIntention {
    @Override
    public String getId() {
        return "java.FlipCommutativeMethodCallIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupOther()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.flipCommutativeMethodCallDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.flipCommutativeMethodCallBefore(),
            JavaIntentionLocalize.flipCommutativeMethodCallAfter()
        ));
    }

    @Override
    protected LocalizeValue getTextForElement(PsiElement element) {
        PsiMethodCallExpression call = (PsiMethodCallExpression) element;
        PsiReferenceExpression methodExpression =
            call.getMethodExpression();
        String methodName = methodExpression.getReferenceName();
        assert methodName != null;
        if ("equals".equals(methodName) ||
            "equalsIgnoreCase".equals(methodName)) {
            return IntentionPowerPackLocalize.flipCommutativeMethodCallIntentionName(methodName);
        }
        else {
            return IntentionPowerPackLocalize.flipCommutativeMethodCallIntentionName1(methodName);
        }
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.flipCommutativeMethodCallIntentionFamilyName();
    }

    @Override
    public PsiElementPredicate getElementPredicate() {
        return new FlipCommutativeMethodCallPredicate();
    }

    @Override
    public void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiMethodCallExpression call =
            (PsiMethodCallExpression) element;
        PsiReferenceExpression methodExpression =
            call.getMethodExpression();
        String methodName = methodExpression.getReferenceName();
        PsiExpression target = methodExpression.getQualifierExpression();
        if (target == null) {
            return;
        }
        PsiExpressionList argumentList = call.getArgumentList();
        PsiExpression arg = argumentList.getExpressions()[0];
        PsiExpression strippedTarget =
            ParenthesesUtils.stripParentheses(target);
        if (strippedTarget == null) {
            return;
        }
        PsiExpression strippedArg =
            ParenthesesUtils.stripParentheses(arg);
        if (strippedArg == null) {
            return;
        }
        String callString;
        if (ParenthesesUtils.getPrecedence(strippedArg) >
            ParenthesesUtils.METHOD_CALL_PRECEDENCE) {
            callString = '(' + strippedArg.getText() + ")." + methodName + '(' +
                strippedTarget.getText() + ')';
        }
        else {
            callString = strippedArg.getText() + '.' + methodName + '(' +
                strippedTarget.getText() + ')';
        }
        replaceExpression(callString, call);
    }
}