/*
 * Copyright 2003-2012 Dave Griffith, Bas Leijdekkers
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
package com.intellij.java.impl.ipp.junit;

import com.intellij.java.impl.ipp.base.MutablyNamedIntention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.impl.ipp.psiutils.ImportUtils;
import com.intellij.java.language.codeInsight.AnnotationUtil;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.siyeh.ig.psiutils.BoolUtils;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;

import java.util.List;

@ExtensionImpl
public class FlipAssertLiteralIntention extends MutablyNamedIntention {
    @Override
    public String getId() {
        return "java.FlipAssertLiteralIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupJunit()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.flipAssertLiteralDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.flipAssertLiteralBefore(),
            JavaIntentionLocalize.flipAssertLiteralAfter()
        ));
    }

    @Override
    protected LocalizeValue getTextForElement(PsiElement element) {
        PsiMethodCallExpression call = (PsiMethodCallExpression) element;
        PsiReferenceExpression methodExpression = call.getMethodExpression();
        String fromMethodName = methodExpression.getReferenceName();
        String toMethodName;
        if ("assertTrue".equals(fromMethodName)) {
            toMethodName = "assertFalse";
        }
        else {
            toMethodName = "assertTrue";
        }
        return IntentionPowerPackLocalize.flipAssertLiteralIntentionName(fromMethodName, toMethodName);
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.flipAssertLiteralIntentionFamilyName();
    }

    @Override
    public PsiElementPredicate getElementPredicate() {
        return new AssertTrueOrFalsePredicate();
    }

    @Override
    public void processIntention(PsiElement element) {
        PsiMethodCallExpression call = (PsiMethodCallExpression) element;
        PsiReferenceExpression methodExpression = call.getMethodExpression();
        String fromMethodName = methodExpression.getReferenceName();
        String toMethodName;
        if ("assertTrue".equals(fromMethodName)) {
            toMethodName = "assertFalse";
        }
        else {
            toMethodName = "assertTrue";
        }
        StringBuilder newCall = new StringBuilder();
        PsiElement qualifier = methodExpression.getQualifier();
        if (qualifier == null) {
            PsiMethod containingMethod = PsiTreeUtil.getParentOfType(call, PsiMethod.class);
            if (containingMethod != null && AnnotationUtil.isAnnotated(containingMethod, "org.junit.Test", true)) {
                if (!ImportUtils.addStaticImport("org.junit.Assert", toMethodName, element)) {
                    newCall.append("org.junit.Assert.");
                }
            }
        }
        else {
            newCall.append(qualifier.getText()).append('.');
        }
        newCall.append(toMethodName).append('(');
        PsiExpressionList argumentList = call.getArgumentList();
        PsiExpression[] args = argumentList.getExpressions();
        if (args.length == 1) {
            newCall.append(BoolUtils.getNegatedExpressionText(args[0]));
        }
        else {
            newCall.append(BoolUtils.getNegatedExpressionText(args[1]));
        }
        newCall.append(')');
        replaceExpression(newCall.toString(), call);
    }
}