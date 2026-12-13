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
package com.intellij.java.impl.refactoring.extractclass;

import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.psi.PsiElement;

import java.util.function.Predicate;

/**
 * @author anna
 * @since 2008-08-25
 */
public class BackpointerUtil {
    private BackpointerUtil() {
    }

    @RequiredReadAction
    public static boolean isBackpointerReference(PsiExpression expression, Predicate<PsiField> value) {
        if (expression instanceof PsiParenthesizedExpression parenthesized) {
            return isBackpointerReference(parenthesized.getExpression(), value);
        }
        if (!(expression instanceof PsiReferenceExpression reference)) {
            return false;
        }
        PsiElement qualifier = reference.getQualifier();
        if (qualifier != null && !(qualifier instanceof PsiThisExpression)) {
            return false;
        }
        return reference.resolve() instanceof PsiField field && value.test(field);
    }
}