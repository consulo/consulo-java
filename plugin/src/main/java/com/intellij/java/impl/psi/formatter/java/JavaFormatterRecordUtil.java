// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.java.impl.psi.formatter.java;

import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import com.intellij.java.language.impl.psi.impl.source.tree.JavaElementType;
import com.intellij.java.language.psi.JavaTokenType;
import consulo.language.ast.ASTNode;
import consulo.language.codeStyle.FormatterUtil;
import consulo.language.codeStyle.WrapType;
import consulo.language.codeStyle.property.CodeStyleValues;
import org.jspecify.annotations.Nullable;

final class JavaFormatterRecordUtil {
    private JavaFormatterRecordUtil() {
    }

    /**
     * With some options the formatter leaves the first record component without its indent, for example:
     * <pre>
     * public record(&#64;FirstAnno &#64;SecondAnno String s) {}
     * </pre>
     * could become
     * <pre>
     * public record(&#64;FirstAnno
     * &#64;SecondAnno String s) {
     * }
     * </pre>
     *
     * @return whether the node, an annotation or a type, is such a case
     */
    static boolean shouldAdjustIndentForRecordComponentChild(ASTNode node, CodeStyleValues javaSettings) {
        return !javaSettings.get(JavaCodeStyle.NEW_LINE_AFTER_LPAREN_IN_RECORD_HEADER)
            && !javaSettings.get(JavaCodeStyle.ALIGN_MULTILINE_RECORDS)
            && isAnnotationOnNewLine(javaSettings)
            && isInFirstRecordComponent(node);
    }

    /**
     * @return whether every annotation of a record component is on a line of its own, only components on lines of their own can have that
     */
    static boolean isAnnotationOnNewLine(CodeStyleValues javaSettings) {
        return javaSettings.get(JavaCodeStyle.RECORD_COMPONENTS_WRAP) == WrapType.ALWAYS
            && javaSettings.get(JavaCodeStyle.ANNOTATION_NEW_LINE_IN_RECORD_COMPONENT);
    }

    /**
     * @param node an annotation or a type
     */
    static boolean isInRecordComponent(ASTNode node) {
        return findRecordComponent(node) != null;
    }

    private static boolean isInFirstRecordComponent(ASTNode node) {
        ASTNode component = findRecordComponent(node);
        ASTNode previous = component == null ? null : FormatterUtil.getPreviousNonWhitespaceSibling(component);
        return previous != null && previous.getElementType() == JavaTokenType.LPARENTH;
    }

    private static @Nullable ASTNode findRecordComponent(ASTNode node) {
        ASTNode parent = node.getTreeParent();
        if (parent != null && parent.getElementType() == JavaElementType.MODIFIER_LIST) {
            parent = parent.getTreeParent();
        }
        return parent != null && parent.getElementType() == JavaElementType.RECORD_COMPONENT ? parent : null;
    }
}
