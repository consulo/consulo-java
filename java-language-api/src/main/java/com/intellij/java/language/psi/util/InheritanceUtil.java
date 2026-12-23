/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package com.intellij.java.language.psi.util;

import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import org.jetbrains.annotations.Contract;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Predicate;

public class InheritanceUtil {
    private InheritanceUtil() {
    }

    /**
     * @param aClass    a class to check.
     * @param baseClass supposed base class.
     * @param checkDeep true to check deeper than aClass.super (see {@linkplain PsiClass#isInheritor(PsiClass, boolean)}).
     * @return true if aClass is the baseClass or baseClass inheritor
     */
    public static boolean isInheritorOrSelf(@Nullable PsiClass aClass, @Nullable PsiClass baseClass, boolean checkDeep) {
        if (aClass == null || baseClass == null) {
            return false;
        }
        PsiManager manager = aClass.getManager();
        return manager.areElementsEquivalent(baseClass, aClass) || aClass.isInheritor(baseClass, checkDeep);
    }

    public static boolean processSupers(@Nullable PsiClass aClass, boolean includeSelf, Predicate<PsiClass> superProcessor) {
        if (aClass == null) {
            return true;
        }

        if (includeSelf && !superProcessor.test(aClass)) {
            return false;
        }

        return processSupers(aClass, superProcessor, new HashSet<>());
    }

    private static boolean processSupers(PsiClass aClass, Predicate<PsiClass> superProcessor, Set<PsiClass> visited) {
        if (!visited.add(aClass)) {
            return true;
        }

        for (PsiClass intf : aClass.getInterfaces()) {
            if (!superProcessor.test(intf) || !processSupers(intf, superProcessor, visited)) {
                return false;
            }
        }
        PsiClass superClass = aClass.getSuperClass();
        if (superClass != null) {
            if (!superProcessor.test(superClass) || !processSupers(superClass, superProcessor, visited)) {
                return false;
            }
        }
        return true;
    }

    @Contract("null, _ -> false")
    public static boolean isInheritor(@Nullable PsiType type, String baseClassName) {
        if (type instanceof PsiClassType classType) {
            return isInheritor(classType.resolve(), baseClassName);
        }

        if (type instanceof PsiIntersectionType intersectionType) {
            for (PsiType conjunct : intersectionType.getConjuncts()) {
                if (isInheritor(conjunct, baseClassName)) {
                    return true;
                }
            }
        }

        return false;
    }

    @Contract("null, _ -> false")
    public static boolean isInheritor(@Nullable PsiClass psiClass, String baseClassName) {
        return isInheritor(psiClass, false, baseClassName);
    }

    @Contract("null, _, _ -> false")
    public static boolean isInheritor(@Nullable PsiClass psiClass, boolean strict, String baseClassName) {
        if (psiClass == null) {
            return false;
        }

        PsiClass base = JavaPsiFacade.getInstance(psiClass.getProject()).findClass(baseClassName, psiClass.getResolveScope());
        if (base == null) {
            return false;
        }

        return strict ? psiClass.isInheritor(base, true) : isInheritorOrSelf(psiClass, base, true);
    }

    /**
     * Gets all superclasses. Classes are added to result in DFS order
     *
     * @param aClass
     * @param results
     * @param includeNonProject
     */
    public static void getSuperClasses(PsiClass aClass, Set<PsiClass> results, boolean includeNonProject) {
        getSuperClassesOfList(aClass.getSuperTypes(), results, includeNonProject, new HashSet<>(), aClass.getManager());
    }

    public static LinkedHashSet<PsiClass> getSuperClasses(PsiClass aClass) {
        LinkedHashSet<PsiClass> result = new LinkedHashSet<>();
        getSuperClasses(aClass, result, true);
        return result;
    }

    private static void getSuperClassesOfList(
        PsiClassType[] types,
        Set<PsiClass> results,
        boolean includeNonProject,
        Set<PsiClass> visited,
        PsiManager manager
    ) {
        for (PsiClassType type : types) {
            PsiClass resolved = type.resolve();
            if (resolved != null && visited.add(resolved)) {
                if (includeNonProject || manager.isInProject(resolved)) {
                    results.add(resolved);
                }
                getSuperClassesOfList(resolved.getSuperTypes(), results, includeNonProject, visited, manager);
            }
        }
    }

    @RequiredReadAction
    public static boolean hasEnclosingInstanceInScope(
        PsiClass aClass,
        PsiElement scope,
        boolean isSuperClassAccepted,
        boolean isTypeParamsAccepted
    ) {
        return hasEnclosingInstanceInScope(aClass, scope, psiClass -> isSuperClassAccepted, isTypeParamsAccepted);
    }

    /**
     * @return the class which provides an instance of {@code aClass} at {@code scope}, {@code null} when there is none
     */
    @RequiredReadAction
    public static @Nullable PsiClass findEnclosingInstanceInScope(
        PsiClass aClass,
        PsiElement scope,
        Predicate<? super PsiClass> isSuperClassAccepted,
        boolean isTypeParamsAccepted
    ) {
        PsiManager manager = aClass.getManager();
        PsiElement place = scope;
        while (place != null && !(place instanceof PsiFile)) {
            if (place instanceof PsiClass psiClass) {
                if (isSuperClassAccepted.test(psiClass)) {
                    if (isInheritorOrSelf(psiClass, aClass, true)) {
                        return psiClass;
                    }
                }
                else if (manager.areElementsEquivalent(place, aClass)) {
                    return aClass;
                }
                if (isTypeParamsAccepted && place instanceof PsiTypeParameter) {
                    return psiClass;
                }
            }
            if (place instanceof PsiModifierListOwner modifierListOwner) {
                PsiModifierList modifierList = modifierListOwner.getModifierList();
                if (modifierList != null && modifierList.hasModifierProperty(PsiModifier.STATIC)) {
                    return null;
                }
            }
            place = place.getParent();
        }
        return null;
    }

    @RequiredReadAction
    public static boolean hasEnclosingInstanceInScope(
        PsiClass aClass,
        PsiElement scope,
        Predicate<PsiClass> isSuperClassAccepted,
        boolean isTypeParamsAccepted
    ) {
        PsiManager manager = aClass.getManager();
        PsiElement place = scope;
        while (place != null && place != aClass && !(place instanceof PsiFile)) {
            if (place instanceof PsiClass psiClass) {
                if (isSuperClassAccepted.test(psiClass)) {
                    if (isInheritorOrSelf(psiClass, aClass, true)) {
                        return true;
                    }
                }
                else if (manager.areElementsEquivalent(place, aClass)) {
                    return true;
                }

                if (isTypeParamsAccepted && place instanceof PsiTypeParameter) {
                    return true;
                }
            }
            if (place instanceof PsiModifierListOwner modifierListOwner) {
                PsiModifierList modifierList = modifierListOwner.getModifierList();
                if (modifierList != null && modifierList.hasModifierProperty(PsiModifier.STATIC)) {
                    return false;
                }
            }
            place = place.getParent();
        }
        return place == aClass;
    }

    public static boolean processSuperTypes(PsiType type, boolean includeSelf, Predicate<PsiType> processor) {
        if (includeSelf && !processor.test(type)) {
            return false;
        }
        return processSuperTypes(type, processor, new HashSet<>());
    }

    private static boolean processSuperTypes(PsiType type, Predicate<PsiType> processor, Set<PsiType> visited) {
        if (!visited.add(type)) {
            return true;
        }
        for (PsiType superType : type.getSuperTypes()) {
            if (!processor.test(superType)) {
                return false;
            }
            processSuperTypes(superType, processor, visited);
        }
        return true;
    }
}