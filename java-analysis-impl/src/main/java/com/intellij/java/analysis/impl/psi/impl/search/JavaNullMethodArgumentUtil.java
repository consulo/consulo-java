/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package com.intellij.java.analysis.impl.psi.impl.search;

import com.intellij.java.indexing.search.searches.MethodReferencesSearch;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.util.function.CommonProcessors;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiReference;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.scope.GlobalSearchScopeUtil;
import consulo.language.psi.scope.GlobalSearchScopesCore;
import consulo.language.psi.stub.FileBasedIndex;
import consulo.logging.Logger;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.function.Predicate;

public class JavaNullMethodArgumentUtil {
    private static final Logger LOG = Logger.getInstance(JavaNullMethodArgumentUtil.class);

    public static boolean hasNullArgument(PsiMethod method, int argumentIdx) {
        boolean[] result = {false};
        searchNullArgument(method, argumentIdx, expression -> {
            result[0] = true;
            return false;
        });
        return result[0];
    }

    @RequiredReadAction
    public static void searchNullArgument(PsiMethod method, int argumentIdx, Predicate<PsiExpression> nullArgumentProcessor) {
        PsiParameter parameter = method.getParameterList().getParameters()[argumentIdx];
        if (parameter.getType() instanceof PsiEllipsisType) {
            return;
        }
        Collection<VirtualFile> candidateFiles = getFilesWithPotentialNullPassingCalls(method, argumentIdx);

        long start = System.currentTimeMillis();

        processCallsWithNullArguments(method, argumentIdx, nullArgumentProcessor, candidateFiles);

        long duration = System.currentTimeMillis() - start;
        if (duration > 200) {
            LOG.trace("Long nullable argument search for " + method.getName() + "(" + PsiUtil.getMemberQualifiedName(method) + "): " + duration + "ms, " + candidateFiles.size() + " files");
        }
    }

    @RequiredReadAction
    private static void processCallsWithNullArguments(
        PsiMethod method,
        int argumentIdx,
        Predicate<PsiExpression> nullArgumentProcessor,
        Collection<VirtualFile> candidateFiles
    ) {
        if (candidateFiles.isEmpty()) {
            return;
        }

        GlobalSearchScope scope = GlobalSearchScope.filesScope(method.getProject(), candidateFiles);
        MethodReferencesSearch.search(method, scope, true).forEach(ref -> {
            PsiExpression argument = getCallArgument(ref, argumentIdx);
            if (argument instanceof PsiLiteralExpression && argument.textMatches(PsiKeyword.NULL)) {
                return nullArgumentProcessor.test(argument);
            }
            return true;
        });
    }

    @RequiredReadAction
    private static @Nullable PsiExpression getCallArgument(PsiReference ref, int argumentIdx) {
        PsiExpressionList argumentList = getCallArgumentList(ref.getElement());
        PsiExpression[] arguments = argumentList == null ? PsiExpression.EMPTY_ARRAY : argumentList.getExpressions();
        return argumentIdx < arguments.length ? arguments[argumentIdx] : null;
    }

    @Nullable
    private static PsiExpressionList getCallArgumentList(@Nullable PsiElement psi) {
        PsiElement parent = psi == null ? null : psi.getParent();
        if (parent instanceof PsiCallExpression call) {
            return call.getArgumentList();
        }
        else if (parent instanceof PsiAnonymousClass anonymousClass) {
            return anonymousClass.getArgumentList();
        }
        return null;
    }

    private static Collection<VirtualFile> getFilesWithPotentialNullPassingCalls(PsiMethod method, int parameterIndex) {
        FileBasedIndex fileBasedIndex = FileBasedIndex.getInstance();
        CommonProcessors.CollectProcessor<VirtualFile> collector = new CommonProcessors.CollectProcessor<>(new ArrayList<>());
        GlobalSearchScope searchScope = GlobalSearchScopeUtil.toGlobalSearchScope(method.getUseScope(), method.getProject());
        searchScope = searchScope.intersectWith(GlobalSearchScopesCore.projectProductionScope(method.getProject()));
        fileBasedIndex.getFilesWithKey(
            JavaNullMethodArgumentIndex.INDEX_ID,
            Collections.singleton(new JavaNullMethodArgumentIndex.MethodCallData(method.getName(), parameterIndex)),
            collector,
            searchScope
        );
        return collector.getResults();
    }
}
