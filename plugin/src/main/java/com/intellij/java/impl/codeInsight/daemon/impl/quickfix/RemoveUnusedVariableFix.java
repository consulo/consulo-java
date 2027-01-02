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

import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiField;
import com.intellij.java.language.psi.PsiVariable;
import com.intellij.java.language.psi.util.PsiExpressionTrimRenderer;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.ApplicationManager;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.highlight.HighlightManager;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiUtilCore;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;

import java.util.ArrayList;
import java.util.List;

public class RemoveUnusedVariableFix implements LocalQuickFix {
    private static final Logger LOG = Logger.getInstance(RemoveUnusedVariableFix.class);
    private final PsiVariable myVariable;

    public RemoveUnusedVariableFix(PsiVariable variable) {
        myVariable = variable;
    }

    @Override
    public LocalizeValue getName() {
        if (myVariable instanceof PsiField) {
            return JavaQuickFixLocalize.removeUnusedField(myVariable.getName());
        }
        else {
            return JavaQuickFixLocalize.removeUnusedVariable(myVariable.getName());
        }
    }

    @Override
    public boolean isAvailable(ProblemDescriptor descriptor) {
        return
            myVariable != null
                && myVariable.isValid()
                && myVariable.getManager().isInProject(myVariable)
            ;
    }

    @Override
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        Editor editor = descriptor.getEditor();
        if (!FileModificationService.getInstance().prepareFileForWrite(myVariable.getContainingFile())) {
            return;
        }
        removeVariableAndReferencingStatements(editor);
    }

    private void removeVariableAndReferencingStatements(Editor editor) {
        List<PsiElement> sideEffects = new ArrayList<PsiElement>();
        boolean[] canCopeWithSideEffects = {true};
        final List<PsiElement> references = collectReferences(myVariable);
        try {
            // check for side effects
            for (PsiElement element : references) {
                Boolean result = RemoveUnusedVariableUtil.processUsage(element, myVariable, sideEffects, RemoveUnusedVariableUtil.CANCEL);
                if (result == null) {
                    return;
                }
                canCopeWithSideEffects[0] &= result;
            }
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
        }

        final int deleteMode = showSideEffectsWarning(sideEffects, myVariable, editor, canCopeWithSideEffects[0]);

        ApplicationManager.getApplication().runWriteAction(new Runnable() {
            @Override
            public void run() {
                try {
                    RemoveUnusedVariableUtil.deleteReferences(myVariable, references, deleteMode);
                }
                catch (IncorrectOperationException e) {
                    LOG.error(e);
                }
            }
        });
    }

    public static int showSideEffectsWarning(List<PsiElement> sideEffects,
                                             PsiVariable variable,
                                             Editor editor,
                                             boolean canCopeWithSideEffects,
                                             String beforeText,
                                             String afterText) {
        if (sideEffects.isEmpty()) {
            return RemoveUnusedVariableUtil.DELETE_ALL;
        }
        if (ApplicationManager.getApplication().isUnitTestMode()) {
            return canCopeWithSideEffects
                ? RemoveUnusedVariableUtil.MAKE_STATEMENT
                : RemoveUnusedVariableUtil.DELETE_ALL;
        }
        Project project = editor.getProject();
        HighlightManager highlightManager = HighlightManager.getInstance(project);
        PsiElement[] elements = PsiUtilCore.toPsiElementArray(sideEffects);
        highlightManager.addOccurrenceHighlights(editor, elements, EditorColors.SEARCH_RESULT_ATTRIBUTES, true, null);

        SideEffectWarningDialog dialog = new SideEffectWarningDialog(project, false, variable, beforeText, afterText, canCopeWithSideEffects);
        dialog.show();
        return dialog.getExitCode();
    }

    private static int showSideEffectsWarning(List<PsiElement> sideEffects,
                                              PsiVariable variable,
                                              Editor editor,
                                              boolean canCopeWithSideEffects) {
        String text;
        if (sideEffects.isEmpty()) {
            text = "";
        }
        else {
            PsiElement sideEffect = sideEffects.get(0);
            if (sideEffect instanceof PsiExpression) {
                text = PsiExpressionTrimRenderer.render((PsiExpression) sideEffect);
            }
            else {
                text = sideEffect.getText();
            }
        }
        return showSideEffectsWarning(sideEffects, variable, editor, canCopeWithSideEffects, text, text);
    }

    private static List<PsiElement> collectReferences(PsiVariable variable) {
        List<PsiElement> references = new ArrayList<>();
        PsiElement context = variable instanceof PsiField field ? field.getContainingClass() : PsiUtil.getVariableCodeBlock(variable, null);
        if (context != null) {
            RemoveUnusedVariableUtil.collectReferences(context, variable, references);
        }
        // do not forget to delete variable declaration
        references.add(variable);
        return references;
    }

    @Override
    @RequiredReadAction
    public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
        PsiFile psiFile = previewDescriptor.getFile();
        if (myVariable.getContainingFile() != psiFile.getOriginalFile()) {
            return IntentionPreviewInfo.EMPTY;
        }
        PsiVariable variable = PsiTreeUtil.findSameElementInCopy(myVariable, psiFile);
        List<PsiElement> references = collectReferences(variable);
        List<PsiElement> sideEffects = new ArrayList<>();
        boolean canCopeWithSideEffects = true;
        for (PsiElement element : references) {
            Boolean result = RemoveUnusedVariableUtil.processUsage(element, variable, sideEffects, RemoveUnusedVariableUtil.CANCEL);
            if (result == null) {
                return IntentionPreviewInfo.EMPTY;
            }
            canCopeWithSideEffects &= result;
        }
        int deleteMode = canCopeWithSideEffects && !sideEffects.isEmpty()
            ? RemoveUnusedVariableUtil.MAKE_STATEMENT
            : RemoveUnusedVariableUtil.DELETE_ALL;
        RemoveUnusedVariableUtil.deleteReferences(variable, references, deleteMode);
        return IntentionPreviewInfo.DIFF;
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }
}
