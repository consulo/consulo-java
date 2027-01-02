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
package com.intellij.java.impl.codeInsight.daemon.impl.quickfix;

import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.impl.codeInsight.ExceptionUtil;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.codeEditor.Editor;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.Language;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.SingleFixIntentionTool;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * @author mike
 */
@ExtensionImpl
public class AddRuntimeExceptionToThrowsAction extends SingleFixIntentionTool {
    @Override
    public String getId() {
        return "java.AddRuntimeExceptionToThrowsAction";
    }

    @Override
    public Language getLanguage() {
        return JavaLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupDeclaration()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.addRuntimeExceptionToThrowsDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.addRuntimeExceptionToThrowsBefore(),
            JavaIntentionLocalize.addRuntimeExceptionToThrowsAfter()
        ));
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }

    @Override
    public LocalizeValue getName() {
        return JavaQuickFixLocalize.addRuntimeExceptionToThrowsText();
    }

    @Override
    protected void applyFix(IntentionContext context) {
        Project project = context.project();
        Editor editor = context.editor();
        PsiFile file = context.file();
        if (!FileModificationService.getInstance().prepareFileForWrite(file)) {
            return;
        }

        PsiDocumentManager.getInstance(project).commitAllDocuments();

        PsiClassType aClass = getRuntimeExceptionAtCaret(editor, file);
        PsiMethod method = PsiTreeUtil.getParentOfType(elementAtCaret(editor, file), PsiMethod.class);

        AddExceptionToThrowsFix.addExceptionsToThrowsList(project, method, Collections.singleton(aClass));
    }


    private static boolean isMethodThrows(PsiMethod method, PsiClassType exception) {
        PsiClassType[] throwsTypes = method.getThrowsList().getReferencedTypes();
        for (PsiClassType throwsType : throwsTypes) {
            if (throwsType.isAssignableFrom(exception)) {
                return true;
            }
        }
        return false;
    }

    @Override
    @RequiredReadAction
    protected @Nullable LocalizeValue getFixName(IntentionContext context) {
        Editor editor = context.editor();
        PsiFile file = context.file();
        if (!(file instanceof PsiJavaFile)) {
            return null;
        }
        PsiClassType exception = getRuntimeExceptionAtCaret(editor, file);
        if (exception == null) {
            return null;
        }

        PsiMethod method = PsiTreeUtil.getParentOfType(elementAtCaret(editor, file), PsiMethod.class);
        if (method == null || !method.getThrowsList().isPhysical()) {
            return null;
        }

        return !isMethodThrows(method, exception) ? getName() : null;
    }

    private static PsiClassType getRuntimeExceptionAtCaret(Editor editor, PsiFile file) {
        PsiElement element = elementAtCaret(editor, file);
        if (element == null) {
            return null;
        }
        PsiThrowStatement expression = PsiTreeUtil.getParentOfType(element, PsiThrowStatement.class);
        if (expression == null) {
            return null;
        }
        PsiExpression exception = expression.getException();
        if (exception == null) {
            return null;
        }
        PsiType type = exception.getType();
        if (!(type instanceof PsiClassType)) {
            return null;
        }
        if (!ExceptionUtil.isUncheckedException((PsiClassType) type)) {
            return null;
        }
        return (PsiClassType) type;
    }

    private static PsiElement elementAtCaret(Editor editor, PsiFile file) {
        int offset = editor.getCaretModel().getOffset();
        return file.findElementAt(offset);
    }
}
