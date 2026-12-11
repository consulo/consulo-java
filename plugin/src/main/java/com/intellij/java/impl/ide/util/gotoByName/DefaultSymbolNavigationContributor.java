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
package com.intellij.java.impl.ide.util.gotoByName;

import com.intellij.java.language.impl.psi.impl.PsiSuperMethodImplUtil;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiMember;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.search.PsiShortNamesCache;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.progress.ProgressManager;
import consulo.content.scope.SearchScope;
import consulo.ide.navigation.GotoSymbolContributor;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.search.FindSymbolParameters;
import consulo.language.psi.stub.IdFilter;
import consulo.logging.Logger;
import consulo.navigation.NavigationItem;
import consulo.project.content.scope.ProjectAwareSearchScope;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.function.Predicate;

@ExtensionImpl
public class DefaultSymbolNavigationContributor implements GotoSymbolContributor {
    private static final Logger LOGGER = Logger.getInstance(DefaultSymbolNavigationContributor.class);

    private static boolean isOpenable(PsiMember member) {
        return member.getContainingFile().getVirtualFile() != null;
    }

    private static boolean hasSuperMethod(PsiMethod method) {
        PsiClass containingClass = method.getContainingClass();
        if (containingClass == null) {
            return false;
        }

        for (PsiMethod candidate : containingClass.findMethodsByName(method.getName(), true)) {
            if (candidate.getContainingClass() != containingClass && PsiSuperMethodImplUtil.isSuperMethodSmart(method, candidate)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void processNames(Predicate<String> processor, SearchScope scope, @Nullable IdFilter filter) {
        PsiShortNamesCache cache = PsiShortNamesCache.getInstance(((ProjectAwareSearchScope) scope).getProject());
        cache.processAllClassNames(processor, (GlobalSearchScope) scope, filter);
        cache.processAllFieldNames(processor, (GlobalSearchScope) scope, filter);
        cache.processAllMethodNames(processor, (GlobalSearchScope) scope, filter);
    }

    @Override
    public void processElementsWithName(String name, final Predicate<NavigationItem> processor,
                                        FindSymbolParameters parameters) {

        GlobalSearchScope scope = (GlobalSearchScope) parameters.getSearchScope();
        IdFilter filter = parameters.getIdFilter();
        PsiShortNamesCache cache = PsiShortNamesCache.getInstance(scope.getProject());
        //noinspection UnusedDeclaration
        final Set<PsiMethod> collectedMethods = new HashSet<PsiMethod>();
        boolean success = cache.processFieldsWithName(name, field -> !isOpenable(field) || processor.test(field), scope, filter) &&
            cache.processClassesWithName(name, aClass -> {
                if (isOpenable(aClass)) {
                    return processor.test(aClass);
                }
                return true;
            }, scope, filter) &&
            cache.processMethodsWithName(name, method -> {
                if (!method.isConstructor() && isOpenable(method)) {
                    collectedMethods.add(method);
                }
                return true;
            }, scope, filter);
        if (success) {
            // hashSuperMethod accesses index and can not be invoked without risk of the deadlock in processMethodsWithName
            Iterator<PsiMethod> iterator = collectedMethods.iterator();
            while (iterator.hasNext()) {
                PsiMethod method = iterator.next();
                if (!hasSuperMethod(method) && !processor.test(method)) {
                    return;
                }
                ProgressManager.checkCanceled();
                iterator.remove();
            }
        }
    }
}
