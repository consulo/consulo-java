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
package com.intellij.java.impl.refactoring.introduceVariable;

import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManagerImpl;
import com.intellij.java.language.psi.PsiExpression;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.language.editor.highlight.HighlightManager;
import consulo.language.editor.refactoring.introduce.inplace.OccurrencesChooser;
import consulo.language.editor.refactoring.ui.ConflictsDialogDescriptor;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.UIAccess;
import consulo.util.collection.MultiMap;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class IntroduceVariableHandler extends IntroduceVariableBase implements JavaIntroduceVariableHandlerBase {
    @Override
    @RequiredUIAccess
    public void invoke(Project project, Editor editor, PsiExpression expression) {
        invokeImpl(project, expression, editor);
    }

    @Override
    @RequiredUIAccess
    public CompletableFuture<@Nullable IntroduceVariableSettings> getSettingsAsync(
        Project project,
        Editor editor,
        PsiExpression expr,
        PsiExpression[] occurrences,
        TypeSelectorManagerImpl typeSelectorManager,
        boolean declareFinalIfAll,
        boolean anyAssignmentLHS,
        InputValidator validator,
        PsiElement anchor,
        OccurrencesChooser.ReplaceChoice replaceChoice
    ) {
        if (replaceChoice != null) {
            return super.getSettingsAsync(
                project,
                editor,
                expr,
                occurrences,
                typeSelectorManager,
                declareFinalIfAll,
                anyAssignmentLHS,
                validator,
                anchor,
                replaceChoice
            );
        }
        List<RangeHighlighter> highlighters = new ArrayList<>();
        HighlightManager highlightManager = editor != null ? HighlightManager.getInstance(project) : null;
        if (highlightManager != null && occurrences.length > 1) {
            highlightManager.addOccurrenceHighlights(editor, occurrences, EditorColors.SEARCH_RESULT_ATTRIBUTES, true, highlighters);
        }

        IntroduceVariableDialog dialog = new IntroduceVariableDialog(
            project, expr, occurrences.length, anyAssignmentLHS, declareFinalIfAll,
            typeSelectorManager,
            validator
        );
        return dialog.showAndGetAsync().whenComplete((settings, error) -> {
            if (highlightManager != null) {
                for (RangeHighlighter highlighter : highlighters) {
                    highlightManager.removeSegmentHighlighter(editor, highlighter);
                }
            }
        });
    }

    @Override
    @RequiredUIAccess
    protected void showErrorMessage(Project project, Editor editor, LocalizeValue message) {
        CommonRefactoringUtil.showErrorHint(project, editor, message, REFACTORING_NAME, HelpID.INTRODUCE_VARIABLE);
    }

    @Override
    @RequiredUIAccess
    protected CompletableFuture<Boolean> reportConflictsAsync(
        MultiMap<PsiElement, LocalizeValue> conflicts,
        Project project,
        IntroduceVariableSettings settings
    ) {
        ConflictsDialogDescriptor conflictsDialog = new ConflictsDialogDescriptor(project, conflicts);
        UIAccess uiAccess = UIAccess.current();
        return conflictsDialog.showAsync().thenApplyAsync(ok -> {
            if (!ok && conflictsDialog.isShowConflicts() && settings instanceof IntroduceVariableDialog dialog) {
                dialog.closeCancelAction();
            }
            return ok;
        }, uiAccess);
    }
}
