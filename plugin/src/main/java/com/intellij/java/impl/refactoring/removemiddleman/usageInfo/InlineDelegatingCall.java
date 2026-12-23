/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package com.intellij.java.impl.refactoring.removemiddleman.usageInfo;

import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiExpressionList;
import com.intellij.java.language.psi.PsiMethodCallExpression;
import com.intellij.java.language.psi.PsiReferenceExpression;
import consulo.annotation.access.RequiredWriteAction;
import consulo.language.psi.*;
import com.intellij.java.impl.refactoring.psi.MutationUtils;
import consulo.language.editor.refactoring.util.FixableUsageInfo;
import consulo.language.util.IncorrectOperationException;

public class InlineDelegatingCall extends FixableUsageInfo {
    private final PsiMethodCallExpression expression;
    private final String myAccess;
    private final String delegatingName;
    private final int[] parameterPermutation;

    public InlineDelegatingCall(
        PsiMethodCallExpression expression,
        int[] parameterPermutation,
        String access,
        String delegatingName
    ) {
        super(expression);
        this.expression = expression;
        this.parameterPermutation = parameterPermutation;
        myAccess = access;
        this.delegatingName = delegatingName;
    }

    @Override
    @RequiredWriteAction
    public void fixUsage() throws IncorrectOperationException {
        StringBuilder replacementText = new StringBuilder();
        PsiReferenceExpression methodExpression = expression.getMethodExpression();
        PsiElement qualifier = methodExpression.getQualifier();
        if (qualifier != null) {
            String qualifierText = qualifier.getText();
            replacementText.append(qualifierText + '.');
        }
        replacementText.append(myAccess).append(".");
        replacementText.append(delegatingName).append('(');
        PsiExpressionList argumentList = expression.getArgumentList();
        PsiExpression[] args = argumentList.getExpressions();
        boolean first = true;
        for (int i : parameterPermutation) {
            if (!first) {
                replacementText.append(", ");
            }
            first = false;
            String argText = args[i].getText();
            replacementText.append(argText);
        }
        replacementText.append(')');
        String replacementTextString = replacementText.toString();
        MutationUtils.replaceExpression(replacementTextString, expression);
    }
}
