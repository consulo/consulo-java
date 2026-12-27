// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.java.impl.refactoring.util;

import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import com.intellij.java.language.codeInsight.AnnotationTargetUtil;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiAnnotation;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiDeclarationStatement;
import com.intellij.java.language.psi.PsiElementFactory;
import com.intellij.java.language.psi.PsiJavaToken;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiModifier;
import com.intellij.java.language.psi.PsiModifierList;
import com.intellij.java.language.psi.PsiType;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.psi.PsiElement;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Puts modifiers and annotations into their usual order.
 */
public final class ModifierListUtil {
    private static final List<String> MODIFIER_ORDER = List.of(
        PsiModifier.PUBLIC,
        PsiModifier.PROTECTED,
        PsiModifier.PRIVATE,
        PsiModifier.ABSTRACT,
        PsiModifier.DEFAULT,
        PsiModifier.STATIC,
        PsiModifier.FINAL,
        PsiModifier.TRANSIENT,
        PsiModifier.VOLATILE,
        PsiModifier.SYNCHRONIZED,
        PsiModifier.NATIVE,
        PsiModifier.STRICTFP,
        PsiModifier.TRANSITIVE,
        PsiModifier.SEALED,
        PsiModifier.NON_SEALED
    );

    /**
     * The order of the keywords.
     */
    public static final Comparator<String> MODIFIER_COMPARATOR = Comparator.<String>comparingInt(modifier -> {
        int index = MODIFIER_ORDER.indexOf(modifier);
        return index < 0 ? MODIFIER_ORDER.size() : index;
    }).thenComparing(Comparator.naturalOrder());

    private ModifierListUtil() {
    }

    /**
     * The order of the annotations among each other stays as it is.
     *
     * @param allowAfterModifiers   whether an annotation of a type may stay after the modifiers when it is there
     * @param typeAnnotationsAtType whether the annotations of a type always go next to it
     * @return a new list with everything but the comments of the old one, {@code null} if the old one is in order
     * @see JavaCodeStyle#GENERATE_USE_TYPE_ANNOTATION_BEFORE_TYPE
     */
    @RequiredReadAction
    public static @Nullable PsiModifierList createSortedModifierList(
        PsiModifierList modifierList,
        boolean allowAfterModifiers,
        boolean typeAnnotationsAtType
    ) {
        List<String> old = new ArrayList<>();
        for (PsiElement child : modifierList.getChildren()) {
            if (child instanceof PsiJavaToken || child instanceof PsiAnnotation) {
                old.add(child.getText());
            }
        }
        List<String> sorted = getSortedModifiers(modifierList, allowAfterModifiers, typeAnnotationsAtType);
        if (sorted.equals(old)) {
            return null;
        }

        String text = String.join(" ", sorted);
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(modifierList.getProject());
        if (modifierList.getParent() instanceof PsiClass) {
            PsiDeclarationStatement declaration =
                (PsiDeclarationStatement) factory.createStatementFromText((text + " class X {}").trim(), modifierList);
            return ((PsiClass) declaration.getDeclaredElements()[0]).getModifierList();
        }
        return factory.createMethodFromText((text + " void x() {}").trim(), modifierList).getModifierList();
    }

    @RequiredReadAction
    private static List<String> getSortedModifiers(
        PsiModifierList modifierList,
        boolean allowAfterModifiers,
        boolean typeAnnotationsAtType
    ) {
        List<String> modifiers = new ArrayList<>();
        List<PsiAnnotation> typeAnnotations = new ArrayList<>();
        List<PsiAnnotation> annotations = new ArrayList<>();
        for (PsiElement child : modifierList.getChildren()) {
            if (child instanceof PsiJavaToken) {
                modifiers.add(child.getText());
            }
            else if (child instanceof PsiAnnotation annotation) {
                boolean atType = isOfType(annotation, modifierList)
                    && (typeAnnotationsAtType || allowAfterModifiers && !modifiers.isEmpty());
                (atType ? typeAnnotations : annotations).add(annotation);
            }
        }

        modifiers.sort(MODIFIER_COMPARATOR);

        List<String> result = new ArrayList<>();
        annotations.forEach(annotation -> result.add(annotation.getText()));
        result.addAll(modifiers);
        typeAnnotations.forEach(annotation -> result.add(annotation.getText()));
        return result;
    }

    /**
     * @return whether the annotation may be one of the type after the modifiers, there is none in front of {@code void}
     */
    @RequiredReadAction
    public static boolean isOfType(PsiAnnotation annotation, PsiModifierList modifierList) {
        return AnnotationTargetUtil.isTypeAnnotation(annotation)
            && !(modifierList.getParent() instanceof PsiMethod method && PsiType.VOID.equals(method.getReturnType()));
    }
}
