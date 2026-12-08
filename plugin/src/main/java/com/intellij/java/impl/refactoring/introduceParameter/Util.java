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
package com.intellij.java.impl.refactoring.introduceParameter;

import com.intellij.java.impl.refactoring.introduceField.ElementToWorkOn;
import com.intellij.java.indexing.search.searches.OverridingMethodsSearch;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PropertyUtil;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.psi.PsiElement;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.usage.UsageInfo;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.primitive.ints.IntList;
import consulo.util.collection.primitive.ints.IntLists;
import consulo.util.collection.primitive.ints.IntSet;
import consulo.util.collection.primitive.ints.IntSets;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.PrimitiveIterator;

/**
 * @author dsl
 * @since 2002-05-06
 */
public class Util {
    @RequiredReadAction
    public static void analyzeExpression(
        PsiExpression expr,
        List<UsageInfo> localVars,
        List<UsageInfo> classMemberRefs,
        List<UsageInfo> params
    ) {

        if (expr instanceof PsiThisExpression || expr instanceof PsiSuperExpression) {
            classMemberRefs.add(new ClassMemberInExprUsageInfo(expr));
        }
        else if (expr instanceof PsiReferenceExpression refExpr) {
            PsiElement subj = refExpr.resolve();

            if (subj instanceof PsiParameter) {
                params.add(new ParameterInExprUsageInfo(refExpr));
            }
            else if (subj instanceof PsiLocalVariable) {
                localVars.add(new LocalVariableInExprUsageInfo(refExpr));
            }
            else if (subj instanceof PsiField || subj instanceof PsiMethod) {
                classMemberRefs.add(new ClassMemberInExprUsageInfo(refExpr));
            }
        }

        PsiElement[] children = expr.getChildren();

        for (PsiElement child : children) {
            if (child instanceof PsiExpression) {
                analyzeExpression((PsiExpression) child, localVars, classMemberRefs, params);
            }
        }
    }

    private static PsiElement getPhysical(PsiElement expr) {
        PsiElement physicalElement = expr.getUserData(ElementToWorkOn.PARENT);
        if (physicalElement != null) {
            expr = physicalElement;
        }
        return expr;
    }

    public static PsiMethod getContainingMethod(PsiElement expr) {
        return PsiTreeUtil.getParentOfType(getPhysical(expr), PsiMethod.class);
    }

    public static boolean isAncestor(PsiElement ancestor, PsiElement element, boolean strict) {
        return PsiTreeUtil.isAncestor(getPhysical(ancestor), getPhysical(element), strict);
    }

    @RequiredReadAction
    public static boolean anyFieldsWithGettersPresent(List<UsageInfo> classMemberRefs) {
        for (UsageInfo usageInfo : classMemberRefs) {
            if (usageInfo.getElement() instanceof PsiReferenceExpression refExpr && refExpr.resolve() instanceof PsiField field) {
                PsiMethod getterPrototype = PropertyUtil.generateGetterPrototype(field);

                PsiMethod getter = field.getContainingClass().findMethodBySignature(getterPrototype, true);

                if (getter != null) {
                    return true;
                }
            }
        }

        return false;
    }

    // returns parameters that are used solely in specified expression
    public static IntList findParametersToRemove(
        PsiMethod method,
        PsiExpression expr,
        PsiExpression @Nullable [] occurences
    ) {
        final PsiParameter[] parameters = method.getParameterList().getParameters();
        if (parameters.length == 0) {
            return IntLists.newArrayList();
        }

        PsiMethod[] overridingMethods = OverridingMethodsSearch.search(method, true).toArray(PsiMethod.EMPTY_ARRAY);
        PsiMethod[] allMethods = ArrayUtil.append(overridingMethods, method);

        final IntSet suspects = IntSets.newHashSet();
        expr.accept(new JavaRecursiveElementWalkingVisitor() {
            @Override
            @RequiredReadAction
            public void visitReferenceExpression(PsiReferenceExpression expression) {
                super.visitReferenceExpression(expression);
                PsiElement resolved = expression.resolve();
                if (resolved instanceof PsiParameter) {
                    int i = ArrayUtil.find(parameters, resolved);
                    if (i != -1) {
                        suspects.add(i);
                    }
                }
            }
        });

        PrimitiveIterator.OfInt iterator = suspects.iterator();
        while (iterator.hasNext()) {
            int paramNum = iterator.nextInt();
            for (PsiMethod psiMethod : allMethods) {
                PsiParameter[] psiParameters = psiMethod.getParameterList().getParameters();
                if (paramNum >= psiParameters.length) {
                    continue;
                }
                PsiParameter parameter = psiParameters[paramNum];
                if (!ReferencesSearch.search(parameter, parameter.getResolveScope(), false).forEach(reference -> {
                    PsiElement element = reference.getElement();
                    boolean stillCanBeRemoved = false;
                    if (element != null) {
                        stillCanBeRemoved = isAncestor(expr, element, false) || PsiUtil.isInsideJavadocComment(getPhysical(element));
                        if (!stillCanBeRemoved && occurences != null) {
                            for (PsiExpression occurence : occurences) {
                                if (isAncestor(occurence, element, false)) {
                                    stillCanBeRemoved = true;
                                    break;
                                }
                            }
                        }
                    }
                    if (!stillCanBeRemoved) {
                        iterator.remove();
                        return false;
                    }
                    return true;
                })) {
                    break;
                }
            }
        }

        return IntLists.newArrayList(suspects.toArray());
    }
}
