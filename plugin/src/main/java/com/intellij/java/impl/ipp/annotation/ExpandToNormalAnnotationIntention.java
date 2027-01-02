/*
 * Copyright 2010-2011 Bas Leijdekkers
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
package com.intellij.java.impl.ipp.annotation;

import com.intellij.java.impl.ipp.base.MutablyNamedIntention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.codeEditor.CaretModel;
import consulo.codeEditor.Editor;
import consulo.fileEditor.FileEditorManager;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

import java.util.List;

@ExtensionImpl
public class ExpandToNormalAnnotationIntention extends MutablyNamedIntention {
    @Override
    public String getId() {
        return "java.ExpandToNormalAnnotationIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupAnnotations()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.expandToNormalAnnotationDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.expandToNormalAnnotationBefore(),
            JavaIntentionLocalize.expandToNormalAnnotationAfter()
        ));
    }

    @Override
    protected LocalizeValue getTextForElement(PsiElement element) {
        PsiNameValuePair annotation = (PsiNameValuePair) element;
        String text = buildReplacementText(annotation);
        return IntentionPowerPackLocalize.expandToNormalAnnotationName(text);
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.expandToNormalAnnotationIntentionFamilyName();
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new ExpandToNormalAnnotationPredicate();
    }

    public static String buildReplacementText(PsiNameValuePair attribute) {
        StringBuilder text = new StringBuilder();
        PsiAnnotationMemberValue value = attribute.getValue();
        text.append("value = ");
        if (value != null) {
            text.append(value.getText());
        }
        return text.toString();
    }

    @Override
    protected void processIntention(PsiElement element) throws IncorrectOperationException {
        PsiNameValuePair attribute = (PsiNameValuePair) element;
        int textOffset = attribute.getTextOffset();
        Project project = attribute.getProject();
        String text = buildReplacementText(attribute);
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
        PsiAnnotation newAnnotation = factory.createAnnotationFromText("@A(" + text + " )", attribute);
        attribute.replace(newAnnotation.getParameterList().getAttributes()[0]);
        FileEditorManager editorManager = FileEditorManager.getInstance(project);
        Editor editor = editorManager.getSelectedTextEditor();
        if (editor == null) {
            return;
        }
        CaretModel caretModel = editor.getCaretModel();
        caretModel.moveToOffset(textOffset + text.length() - 1);
    }
}
