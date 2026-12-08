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
package com.intellij.java.analysis.impl.refactoring.extractMethod;

import com.intellij.java.indexing.search.searches.ClassInheritorsSearch;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.RedundantCastUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.content.scope.SearchScope;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiReference;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.logging.Logger;
import consulo.util.dataholder.Key;

import java.util.HashMap;
import java.util.Map;

/**
 * @author ven
 */
public class ExtractMethodUtil {
    private static final Key<PsiMethod> RESOLVE_TARGET_KEY = Key.create("RESOLVE_TARGET_KEY");
    private static final Logger LOG = Logger.getInstance(ExtractMethodUtil.class);

    private ExtractMethodUtil() {
    }

    @RequiredReadAction
    public static Map<PsiMethodCallExpression, PsiMethod> encodeOverloadTargets(
        PsiClass targetClass,
        SearchScope processConflictsScope,
        String overloadName,
        PsiElement extractedFragment
    ) {
        Map<PsiMethodCallExpression, PsiMethod> ret = new HashMap<>();
        encodeInClass(targetClass, overloadName, extractedFragment, ret);

        ClassInheritorsSearch.search(targetClass, processConflictsScope, true).forEach(inheritor -> {
            encodeInClass(inheritor, overloadName, extractedFragment, ret);
            return true;
        });

        return ret;
    }

    @RequiredReadAction
    private static void encodeInClass(
        PsiClass aClass,
        String overloadName,
        PsiElement extractedFragment,
        Map<PsiMethodCallExpression, PsiMethod> ret
    ) {
        PsiMethod[] overloads = aClass.findMethodsByName(overloadName, false);
        for (PsiMethod overload : overloads) {
            for (PsiReference ref : ReferencesSearch.search(overload)) {
                PsiElement element = ref.getElement();
                PsiElement parent = element.getParent();
                if (parent instanceof PsiMethodCallExpression call) {
                    if (PsiTreeUtil.isAncestor(extractedFragment, element, false)) {
                        call.putCopyableUserData(RESOLVE_TARGET_KEY, overload);
                    }
                    else {
                        //we assume element won't be invalidated as a result of extraction
                        ret.put(call, overload);
                    }
                }
            }
        }
    }

    @RequiredWriteAction
    public static void decodeOverloadTargets(
        Map<PsiMethodCallExpression, PsiMethod> oldResolves,
        PsiMethod extracted,
        PsiElement oldFragment
    ) {
        PsiCodeBlock body = extracted.getBody();
        assert body != null;
        JavaRecursiveElementVisitor visitor = new JavaRecursiveElementVisitor() {
            @Override
            @RequiredWriteAction
            public void visitMethodCallExpression(PsiMethodCallExpression expression) {
                super.visitMethodCallExpression(expression);
                PsiMethod target = expression.getCopyableUserData(RESOLVE_TARGET_KEY);
                if (target != null) {
                    expression.putCopyableUserData(RESOLVE_TARGET_KEY, null);
                    try {
                        addCastsToEnsureResolveTarget(target, expression);
                    }
                    catch (IncorrectOperationException e) {
                        LOG.error(e);
                    }
                }
            }
        };
        body.accept(visitor);
        oldFragment.accept(visitor);

        for (Map.Entry<PsiMethodCallExpression, PsiMethod> entry : oldResolves.entrySet()) {
            try {
                addCastsToEnsureResolveTarget(entry.getValue(), entry.getKey());
            }
            catch (IncorrectOperationException e) {
                LOG.error(e);
            }
        }
    }

    @RequiredWriteAction
    public static void addCastsToEnsureResolveTarget(PsiMethod oldTarget, PsiMethodCallExpression call) throws IncorrectOperationException {
        PsiMethod newTarget = call.resolveMethod();
        PsiManager manager = oldTarget.getManager();
        PsiElementFactory factory = JavaPsiFacade.getInstance(manager.getProject()).getElementFactory();
        if (!manager.areElementsEquivalent(oldTarget, newTarget)) {
            PsiParameter[] oldParameters = oldTarget.getParameterList().getParameters();
            if (oldParameters.length > 0) {
                PsiMethodCallExpression copy = (PsiMethodCallExpression) call.copy();
                PsiExpression[] args = copy.getArgumentList().getExpressions();
                for (int i = 0; i < args.length; i++) {
                    PsiExpression arg = args[i];
                    PsiType paramType = i < oldParameters.length ? oldParameters[i].getType() : oldParameters[oldParameters.length - 1].getType();
                    PsiTypeCastExpression cast = (PsiTypeCastExpression) factory.createExpressionFromText("(a)b", null);
                    PsiTypeElement typeElement = cast.getCastType();
                    assert typeElement != null;
                    typeElement.replace(factory.createTypeElement(paramType));
                    PsiExpression operand = cast.getOperand();
                    assert operand != null;
                    operand.replace(arg);
                    arg.replace(cast);
                }

                for (int i = 0; i < copy.getArgumentList().getExpressions().length; i++) {
                    PsiExpression oldArg = call.getArgumentList().getExpressions()[i];
                    PsiTypeCastExpression cast = (PsiTypeCastExpression) copy.getArgumentList().getExpressions()[i];
                    if (!RedundantCastUtil.isCastRedundant(cast)) {
                        oldArg.replace(cast);
                    }
                }
            }
        }
    }

    @RequiredWriteAction
    public static void addCastsToEnsureResolveTarget(PsiMethod oldTarget, PsiSubstitutor oldSubstitutor, PsiMethodCallExpression call)
        throws IncorrectOperationException {
        PsiMethod newTarget = call.resolveMethod();
        PsiManager manager = oldTarget.getManager();
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(manager.getProject());
        if (!manager.areElementsEquivalent(oldTarget, newTarget)) {
            PsiParameter[] oldParameters = oldTarget.getParameterList().getParameters();
            if (oldParameters.length > 0) {
                PsiMethodCallExpression copy = (PsiMethodCallExpression) call.copy();
                PsiExpression[] args = copy.getArgumentList().getExpressions();
                for (int i = 0; i < args.length; i++) {
                    PsiExpression arg = args[i];
                    PsiType paramType = i < oldParameters.length ? oldParameters[i].getType() : oldParameters[oldParameters.length - 1].getType();
                    paramType = paramType.annotate(TypeAnnotationProvider.EMPTY);
                    paramType = oldSubstitutor.substitute(paramType);
                    PsiTypeCastExpression cast = (PsiTypeCastExpression) factory.createExpressionFromText("(a)b", null);
                    PsiTypeElement typeElement = cast.getCastType();
                    assert typeElement != null;
                    typeElement.replace(factory.createTypeElement(paramType));
                    PsiExpression operand = cast.getOperand();
                    assert operand != null;
                    operand.replace(arg);
                    arg.replace(cast);
                }

                args = copy.getArgumentList().getExpressions();
                PsiExpression[] oldArgs = call.getArgumentList().getExpressions();
                for (int i = 0; i < args.length; i++) {
                    PsiExpression oldArg = oldArgs[i];
                    PsiTypeCastExpression cast = (PsiTypeCastExpression) args[i];
                    if (!RedundantCastUtil.isCastRedundant(cast)) {
                        oldArg.replace(cast);
                    }
                }
            }
        }
    }
}
