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
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;

import java.util.List;

@ExtensionImpl
public class ReplaceAssertEqualsWithAssertLiteralIntention extends MutablyNamedIntention {
    @Override
    public String getId() {
        return "java.ReplaceAssertEqualsWithAssertLiteralIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupJunit()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.replaceAssertEqualsWithAssertLiteralDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.replaceAssertEqualsWithAssertLiteralBefore(),
            JavaIntentionLocalize.replaceAssertEqualsWithAssertLiteralAfter()
        ));
    }

    @Override
    protected LocalizeValue getTextForElement(PsiElement element) {
        PsiMethodCallExpression call = (PsiMethodCallExpression) element;
        PsiExpressionList argumentList = call.getArgumentList();
        PsiExpression[] args = argumentList.getExpressions();
        String assertString;
        if (args.length == 2) {
            String argText = args[0].getText();
            assertString = getAssertString(argText);
        }
        else {
            String argText = args[1].getText();
            assertString = getAssertString(argText);
        }
        return IntentionPowerPackLocalize.replaceAssertEqualsWithAssertLiteralIntentionName(assertString);
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.replaceAssertEqualsWithAssertLiteralIntentionFamilyName();
    }

    @Override
    public PsiElementPredicate getElementPredicate() {
        return new AssertEqualsWithLiteralPredicate();
    }

    @Override
    public void processIntention(PsiElement element) {
        PsiMethodCallExpression call = (PsiMethodCallExpression) element;
        PsiReferenceExpression expression = call.getMethodExpression();
        PsiExpressionList argumentList = call.getArgumentList();
        PsiExpression[] args = argumentList.getExpressions();
        String assertString;
        String actualArgumentText;
        if (args.length == 2) {
            String argText = args[0].getText();
            PsiExpression otherArg;
            if ("true".equals(argText) || "false".equals(argText) || "null".equals(argText)) {
                otherArg = args[1];
            }
            else {
                otherArg = args[0];
            }
            actualArgumentText = otherArg.getText();
            assertString = getAssertString(argText);
        }
        else {
            String argText = args[1].getText();
            PsiExpression otherArg;
            if ("true".equals(argText) || "false".equals(argText) || "null".equals(argText)) {
                otherArg = args[2];
            }
            else {
                otherArg = args[1];
            }
            actualArgumentText = args[0].getText() + ", " + otherArg.getText();
            assertString = getAssertString(argText);
        }
        PsiElement qualifier = expression.getQualifier();
        StringBuilder newExpression = new StringBuilder();
        if (qualifier == null) {
            PsiMethod containingMethod = PsiTreeUtil.getParentOfType(call, PsiMethod.class);
            if (containingMethod != null && AnnotationUtil.isAnnotated(containingMethod, "org.junit.Test", true)) {
                if (!ImportUtils.addStaticImport("org.junit.Assert", assertString, element)) {
                    newExpression.append("org.junit.Assert.");
                }
            }
        }
        else {
            newExpression.append(qualifier.getText()).append('.');
        }
        newExpression.append(assertString).append('(').append(actualArgumentText).append(')');
        replaceExpression(newExpression.toString(), call);
    }

    private static String getAssertString(String text) {
        if ("true".equals(text)) {
            return "assertTrue";
        }
        if ("false".equals(text)) {
            return "assertFalse";
        }
        return "assertNull";
    }
}
