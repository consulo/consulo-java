/*
 * Copyright 2013-2026 consulo.io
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
package com.intellij.java.impl.psi.impl.source.codeStyle;

import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.JavaRecursiveElementVisitor;
import com.intellij.java.language.psi.PsiElementFactory;
import com.intellij.java.language.psi.PsiJavaFile;
import com.intellij.java.language.psi.PsiLiteralExpression;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.PostFormatProcessor;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;

import java.util.ArrayList;
import java.util.List;

/**
 * Takes the whitespace out of the blank lines of text blocks. It is not in the value of the string, so the value stays the same.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@ExtensionImpl
public class TextBlockPostFormatProcessor implements PostFormatProcessor {
    @Override
    @RequiredWriteAction
    public PsiElement processElement(PsiElement source, CodeStyleSettings settings) {
        if (!isEnabled(settings)) {
            return source;
        }

        PsiElement result = source;
        for (PsiLiteralExpression literal : findTextBlocks(source)) {
            StringBuilder text = new StringBuilder(literal.getText());
            List<TextRange> ranges = findBlankLines(text);
            if (ranges.isEmpty()) {
                continue;
            }
            for (TextRange range : ranges.reversed()) {
                text.delete(range.getStartOffset(), range.getEndOffset());
            }

            PsiElementFactory factory = JavaPsiFacade.getElementFactory(literal.getProject());
            PsiElement replaced = literal.replace(factory.createExpressionFromText(text.toString(), literal));
            if (literal == source) {
                result = replaced;
            }
        }
        return result;
    }

    @Override
    @RequiredWriteAction
    public TextRange processText(PsiFile source, TextRange rangeToReformat, CodeStyleSettings settings) {
        if (!(source instanceof PsiJavaFile) || !isEnabled(settings)) {
            return rangeToReformat;
        }
        PsiDocumentManager documentManager = PsiDocumentManager.getInstance(source.getProject());
        Document document = documentManager.getDocument(source);
        if (document == null) {
            return rangeToReformat;
        }

        List<TextRange> ranges = new ArrayList<>();
        for (PsiLiteralExpression literal : findTextBlocks(source)) {
            int offset = literal.getTextRange().getStartOffset();
            for (TextRange range : findBlankLines(literal.getText())) {
                TextRange inFile = range.shiftRight(offset);
                if (rangeToReformat.contains(inFile)) {
                    ranges.add(inFile);
                }
            }
        }
        if (ranges.isEmpty()) {
            return rangeToReformat;
        }

        int removed = 0;
        for (TextRange range : ranges.reversed()) {
            document.deleteString(range.getStartOffset(), range.getEndOffset());
            removed += range.getLength();
        }
        documentManager.commitDocument(document);
        return rangeToReformat.grown(-removed);
    }

    @Override
    public boolean isWhitespaceOnly() {
        return true;
    }

    private static boolean isEnabled(CodeStyleSettings settings) {
        return JavaCodeStyle.of(settings).get(JavaCodeStyle.STRIP_WHITESPACE_FROM_BLANK_LINES_IN_TEXT_BLOCKS);
    }

    /**
     * @return in the order of the text
     */
    @RequiredReadAction
    private static List<PsiLiteralExpression> findTextBlocks(PsiElement source) {
        List<PsiLiteralExpression> result = new ArrayList<>();
        source.accept(new JavaRecursiveElementVisitor() {
            @Override
            public void visitLiteralExpression(PsiLiteralExpression expression) {
                if (expression.isTextBlock()) {
                    result.add(expression);
                }
            }
        });
        return result;
    }

    /**
     * @return where the whitespace of the blank lines is, the line with the closing quotes is not blank
     */
    private static List<TextRange> findBlankLines(CharSequence text) {
        List<TextRange> result = new ArrayList<>();
        int lineStart = -1;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                if (lineStart >= 0 && lineStart < i) {
                    result.add(new TextRange(lineStart, i));
                }
                lineStart = i + 1;
            }
            else if (!Character.isWhitespace(c)) {
                lineStart = -1;
            }
        }
        return result;
    }
}
