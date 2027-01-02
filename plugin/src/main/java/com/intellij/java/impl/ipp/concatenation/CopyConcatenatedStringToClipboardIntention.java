/*
 * Copyright 2008-2012 Bas Leijdekkers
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
package com.intellij.java.impl.ipp.concatenation;

import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.siyeh.ig.psiutils.ExpressionUtils;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.ast.IElementType;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiWhiteSpace;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.ui.ex.awt.CopyPasteManager;

import java.awt.datatransfer.StringSelection;
import java.util.List;

@ExtensionImpl
public class CopyConcatenatedStringToClipboardIntention extends Intention {
    @Override
    public String getId() {
        return "java.SwapMethodCallArgumentsIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupStrings()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.copyConcatenatedStringToClipboardDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.copyConcatenatedStringToClipboardBefore(),
            JavaIntentionLocalize.copyConcatenatedStringToClipboardAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.copyConcatenatedStringToClipboardIntentionName();
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new SimpleStringConcatenationPredicate(false);
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }

    @Override
    protected void processIntention(PsiElement element) throws IncorrectOperationException {
        if (!(element instanceof PsiPolyadicExpression)) {
            return;
        }
        PsiPolyadicExpression concatenationExpression = (PsiPolyadicExpression) element;
        IElementType tokenType = concatenationExpression.getOperationTokenType();
        if (tokenType != JavaTokenType.PLUS) {
            return;
        }
        PsiType type = concatenationExpression.getType();
        if (type == null || !type.equalsToText(CommonClassNames.JAVA_LANG_STRING)) {
            return;
        }
        StringBuilder text = buildConcatenationText(concatenationExpression, new StringBuilder());
        CopyPasteManager.getInstance().setContents(new StringSelection(text.toString()));
    }

    private static StringBuilder buildConcatenationText(PsiPolyadicExpression polyadicExpression, StringBuilder out) {
        for (PsiElement element : polyadicExpression.getChildren()) {
            if (element instanceof PsiExpression) {
                PsiExpression expression = (PsiExpression) element;
                Object value = ExpressionUtils.computeConstantExpression(expression);
                if (value == null) {
                    out.append('?');
                }
                else {
                    out.append(value.toString());
                }
            }
            else if (element instanceof PsiWhiteSpace && element.getText().contains("\n") &&
                (out.length() == 0 || out.charAt(out.length() - 1) != '\n')) {
                out.append('\n');
            }
        }
        return out;
    }
}
