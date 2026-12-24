/*
 * Copyright 2003-2012 Dave Griffith, Bas Leijdekkers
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
package com.intellij.java.impl.ig.fixes;

import com.siyeh.ig.InspectionGadgetsFix;
import com.siyeh.localize.InspectionGadgetsLocalize;
import consulo.annotation.access.RequiredReadAction;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.refactoring.RefactoringFactory;
import consulo.language.editor.refactoring.RenameRefactoring;
import consulo.language.editor.refactoring.rename.RenameHandlerRegistry;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiNamedElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.concurrent.AsyncResult;

public class RenameFix extends InspectionGadgetsFix {
    private final String m_targetName;
    private boolean m_searchInStrings = true;
    private boolean m_searchInNonJavaFiles = true;

    public RenameFix() {
        m_targetName = null;
    }

    public RenameFix(String targetName) {
        m_targetName = targetName;
    }


    public RenameFix(String targetName, boolean searchInStrings, boolean searchInNonJavaFiles) {
        m_targetName = targetName;
        m_searchInStrings = searchInStrings;
        m_searchInNonJavaFiles = searchInNonJavaFiles;
    }

    @Override
    public LocalizeValue getName() {
        return m_targetName == null
            ? InspectionGadgetsLocalize.renameQuickfix()
            : InspectionGadgetsLocalize.renametoQuickfix(m_targetName);
    }

    public String getTargetName() {
        return m_targetName;
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }

    @Override
    @RequiredReadAction
    public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
        if (m_targetName == null || !(previewDescriptor.getPsiElement().getParent() instanceof PsiNamedElement namedElement)) {
            return IntentionPreviewInfo.EMPTY;
        }
        namedElement.setName(m_targetName);
        return IntentionPreviewInfo.DIFF;
    }

    @Override
    public void doFix(Project project, ProblemDescriptor descriptor) {
        PsiElement nameIdentifier = descriptor.getPsiElement();
        PsiElement elementToRename = nameIdentifier.getParent();
        if (m_targetName == null) {
            AsyncResult<DataContext> contextFromFocus = DataManager.getInstance().getDataContextFromFocus();
            contextFromFocus.doWhenDone(context -> RenameHandlerRegistry.getInstance().getRenameHandlerAsync(context).thenAccept(renameHandler -> {
                if (renameHandler != null) {
                    renameHandler.invoke(project, new PsiElement[]{elementToRename}, context);
                }
            }));
        }
        else {
            RefactoringFactory factory = RefactoringFactory.getInstance(project);
            RenameRefactoring renameRefactoring = factory.createRename(elementToRename, m_targetName, m_searchInStrings, m_searchInNonJavaFiles);
            renameRefactoring.run();
        }
    }
}