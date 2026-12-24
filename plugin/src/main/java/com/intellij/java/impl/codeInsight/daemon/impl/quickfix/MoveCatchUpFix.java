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

import com.intellij.java.analysis.impl.codeInsight.daemon.impl.analysis.JavaHighlightUtil;
import com.intellij.java.language.psi.PsiCatchSection;
import com.intellij.java.language.psi.PsiTryStatement;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.inspection.FileModifier;
import consulo.language.editor.intention.SyntheticIntentionAction;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;

public class MoveCatchUpFix implements SyntheticIntentionAction {
    private static final Logger LOG = Logger.getInstance("#com.intellij.codeInsight.daemon.impl.quickfix.DeleteCatchFix");

    private final PsiCatchSection myCatchSection;
    private final PsiCatchSection myMoveBeforeSection;

    public MoveCatchUpFix(PsiCatchSection catchSection, PsiCatchSection moveBeforeSection) {
        this.myCatchSection = catchSection;
        myMoveBeforeSection = moveBeforeSection;
    }

    @Override
    public LocalizeValue getText() {
        return JavaQuickFixLocalize.moveCatchUpText(JavaHighlightUtil.formatType(myCatchSection.getCatchType()), JavaHighlightUtil.formatType(myMoveBeforeSection.getCatchType()));
    }

    @Override
    public boolean isAvailable(Project project, Editor editor, PsiFile file) {
        return myCatchSection.isValid()
            && myCatchSection.getManager().isInProject(myCatchSection)
            && myMoveBeforeSection.isValid()
            && myCatchSection.getCatchType() != null
            && PsiUtil.resolveClassInType(myCatchSection.getCatchType()) != null
            && myMoveBeforeSection.getCatchType() != null
            && PsiUtil.resolveClassInType(myMoveBeforeSection.getCatchType()) != null
            && !myCatchSection.getManager().areElementsEquivalent(
            PsiUtil.resolveClassInType(myCatchSection.getCatchType()),
            PsiUtil.resolveClassInType(myMoveBeforeSection.getCatchType()));
    }

    @Override
    public void invoke(Project project, Editor editor, PsiFile file) {
        if (!FileModificationService.getInstance().prepareFileForWrite(myCatchSection.getContainingFile())) {
            return;
        }
        try {
            PsiTryStatement statement = myCatchSection.getTryStatement();
            statement.addBefore(myCatchSection, myMoveBeforeSection);
            myCatchSection.delete();
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
        }
    }

    @Override
    @RequiredReadAction
    public FileModifier getFileModifierForPreview(PsiFile target) {
        return new MoveCatchUpFix(
            PsiTreeUtil.findSameElementInCopy(myCatchSection, target),
            PsiTreeUtil.findSameElementInCopy(myMoveBeforeSection, target)
        );
    }

    @Override
    public boolean startInWriteAction() {
        return true;
    }
}
