// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.java.impl.psi.formatter.java;

import com.intellij.java.language.JavaFeature;
import com.intellij.java.language.codeInsight.AnnotationUtil;
import com.intellij.java.language.codeInsight.DumbAwareAnnotationUtil;
import com.intellij.java.language.impl.psi.impl.source.tree.JavaElementType;
import com.intellij.java.language.psi.PsiAnnotation;
import com.intellij.java.language.psi.PsiKeyword;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.language.ast.ASTNode;
import consulo.language.codeStyle.FormatterUtil;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiWhiteSpace;
import consulo.language.psi.util.PsiTreeUtil;

import java.util.List;

public final class JavaFormatterAnnotationUtil {
    private static final List<String> KNOWN_TYPE_ANNOTATIONS = List.of(
        AnnotationUtil.NOT_NULL,
        AnnotationUtil.NULLABLE,
        AnnotationUtil.J_SPECIFY_NON_NULL,
        AnnotationUtil.J_SPECIFY_NULLABLE
    );

    private JavaFormatterAnnotationUtil() {
    }

    /**
     * Nothing is resolved while the formatter builds its blocks, so it goes by the imports and the annotations known to be of a type.
     *
     * @return whether the annotation belongs to the type after it, and not to what is declared
     */
    static boolean isTypeAnnotation(ASTNode node) {
        if (!(node.getPsi() instanceof PsiAnnotation annotation) || !PsiUtil.isAvailable(JavaFeature.TYPE_ANNOTATIONS, annotation)) {
            return false;
        }

        PsiElement next = PsiTreeUtil.skipSiblingsForward(annotation, PsiWhiteSpace.class, PsiAnnotation.class);
        if (next instanceof PsiKeyword) {
            return false;
        }

        for (String name : KNOWN_TYPE_ANNOTATIONS) {
            if (DumbAwareAnnotationUtil.isAnnotationMatchesFqn(annotation, name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return whether it is a field with an annotation of its own in front of its modifiers, one of its type doesn't count
     */
    public static boolean isFieldWithAnnotations(ASTNode node) {
        if (node.getElementType() != JavaElementType.FIELD) {
            return false;
        }

        ASTNode modifierList = node.getFirstChildNode();
        if (modifierList == null || modifierList.getElementType() != JavaElementType.MODIFIER_LIST) {
            return false;
        }

        ASTNode child = modifierList.getFirstChildNode();
        while (child != null && child.getElementType() == JavaElementType.ANNOTATION) {
            if (!isTypeAnnotation(child)) {
                return true;
            }
            child = FormatterUtil.getNextNonWhitespaceSibling(child);
        }
        return false;
    }
}
