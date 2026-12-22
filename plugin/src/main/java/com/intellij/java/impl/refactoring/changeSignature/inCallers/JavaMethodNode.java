/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package com.intellij.java.impl.refactoring.changeSignature.inCallers;

import com.intellij.java.indexing.search.searches.MethodReferencesSearch;
import com.intellij.java.language.impl.psi.presentation.java.ClassPresentationUtil;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiFormatUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.refactoring.changeSignature.MethodNodeBase;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiReference;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.project.Project;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.style.StandardColors;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class JavaMethodNode extends MethodNodeBase<PsiMethod> {
    private static final TextAttribute PACKAGE_ATTRIBUTES = new TextAttribute(TextAttribute.STYLE_ITALIC, StandardColors.GRAY);

    protected JavaMethodNode(@Nullable PsiMethod method, Set<PsiMethod> called, Project project) {
        super(method, called, project);
    }

    @Override
    protected MethodNodeBase<PsiMethod> createNode(PsiMethod caller, HashSet<PsiMethod> called) {
        return new JavaMethodNode(caller, called, myProject);
    }

    @Override
    @RequiredReadAction
    protected List<PsiMethod> computeCallers() {
        PsiMethod method = myMethod;
        if (method == null) {
            return List.of();
        }

        PsiReference[] refs =
            MethodReferencesSearch.search(method, GlobalSearchScope.allScope(myProject), true).toArray(PsiReference.EMPTY_ARRAY);

        List<PsiMethod> result = new ArrayList<>();
        for (PsiReference ref : refs) {
            PsiElement element = ref.getElement();
            if (!(element instanceof PsiReferenceExpression refExpr)
                || !(refExpr.getQualifierExpression() instanceof PsiSuperExpression)) {
                PsiElement enclosingContext = PsiTreeUtil.getParentOfType(element, PsiMethod.class, PsiClass.class);
                if (enclosingContext instanceof PsiMethod enclosingMethod
                    && !method.equals(enclosingMethod)
                    && !myCalled.contains(method)) {
                    result.add(enclosingMethod);
                }
                else if (element instanceof PsiClass aClass) {
                    result.add(JavaPsiFacade.getElementFactory(myProject).createMethodFromText(aClass.getName() + "(){}", aClass));
                }
            }
        }
        return result;
    }

    @Override
    @RequiredReadAction
    protected void customizeRendererText(TextItemPresentation presentation) {
        PsiMethod method = myMethod;
        if (method == null) {
            return;
        }

        StringBuilder buffer = new StringBuilder(128);
        PsiClass containingClass = method.getContainingClass();
        if (containingClass != null) {
            buffer.append(ClassPresentationUtil.getNameForClass(containingClass, false).get());
            buffer.append('.');
        }
        String methodText = PsiFormatUtil.formatMethod(
            method,
            PsiSubstitutor.EMPTY,
            PsiFormatUtil.SHOW_NAME | PsiFormatUtil.SHOW_PARAMETERS,
            PsiFormatUtil.SHOW_TYPE
        );
        buffer.append(methodText);
        presentation.append(buffer.toString());

        if (containingClass != null) {
            presentation.append("  (" + getPackageName(containingClass) + ")", PACKAGE_ATTRIBUTES);
        }
    }

    @RequiredReadAction
    private static @Nullable String getPackageName(PsiClass aClass) {
        if (aClass.getContainingFile() instanceof PsiJavaFile javaFile) {
            return javaFile.getPackageName();
        }
        return null;
    }
}
