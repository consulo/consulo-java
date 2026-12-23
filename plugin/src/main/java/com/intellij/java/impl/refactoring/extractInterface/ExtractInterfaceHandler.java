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
package com.intellij.java.impl.refactoring.extractInterface;

import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.extractSuperclass.ExtractSuperClassUtil;
import com.intellij.java.impl.refactoring.memberPullUp.PullUpProcessor;
import com.intellij.java.impl.refactoring.util.classMembers.MemberInfo;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.codeEditor.Editor;
import consulo.codeEditor.ScrollType;
import consulo.dataContext.DataContext;
import consulo.language.editor.refactoring.ElementsHandler;
import consulo.language.editor.refactoring.action.RefactoringActionHandler;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.editor.ui.util.DocCommentPolicy;
import consulo.language.findUsage.DescriptiveNameUtil;
import consulo.language.psi.*;
import consulo.language.util.IncorrectOperationException;
import consulo.localHistory.LocalHistory;
import consulo.localHistory.LocalHistoryAction;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.MultiMap;

import javax.swing.*;

public class ExtractInterfaceHandler implements RefactoringActionHandler, ElementsHandler {
    private static final Logger LOG = Logger.getInstance(ExtractInterfaceHandler.class);

    public static final LocalizeValue REFACTORING_NAME = RefactoringLocalize.extractInterfaceTitle();

    private Project myProject;
    private PsiClass myClass;

    private String myInterfaceName;
    private MemberInfo[] mySelectedMembers;
    private PsiDirectory myTargetDir;
    private DocCommentPolicy myJavaDocPolicy;

    @Override
    @RequiredUIAccess
    public void invoke(Project project, Editor editor, PsiFile file, DataContext dataContext) {
        int offset = editor.getCaretModel().getOffset();
        editor.getScrollingModel().scrollToCaret(ScrollType.MAKE_VISIBLE);
        PsiElement element = file.findElementAt(offset);
        while (true) {
            if (element == null || element instanceof PsiFile) {
                LocalizeValue message =
                    RefactoringLocalize.cannotPerformRefactoringWithReason(RefactoringLocalize.errorWrongCaretPositionClass());
                CommonRefactoringUtil.showErrorHint(project, editor, message, REFACTORING_NAME, HelpID.EXTRACT_INTERFACE);
                return;
            }
            if (element instanceof PsiClass && !(element instanceof PsiAnonymousClass)) {
                invoke(project, new PsiElement[]{element}, dataContext);
                return;
            }
            element = element.getParent();
        }
    }

    @Override
    @RequiredUIAccess
    public void invoke(Project project, PsiElement[] elements, DataContext dataContext) {
        if (elements.length != 1) {
            return;
        }

        myProject = project;
        myClass = (PsiClass) elements[0];

        if (!CommonRefactoringUtil.checkReadOnlyStatus(project, myClass)) {
            return;
        }

        ExtractInterfaceDialog dialog = new ExtractInterfaceDialog(myProject, myClass);
        dialog.showAsync().whenComplete((value, error) -> {
            if (error != null || value == null || !dialog.isExtractSuperclass()) {
                return;
            }
            MultiMap<PsiElement, LocalizeValue> conflicts = new MultiMap<>();
            ExtractSuperClassUtil.checkSuperAccessible(dialog.getTargetDirectory(), conflicts, myClass);
            ExtractSuperClassUtil.showConflicts(dialog, conflicts, myProject).whenComplete((proceed, conflictsError) -> {
                if (conflictsError == null && Boolean.TRUE.equals(proceed)) {
                    extractInterface(dialog);
                }
            });
        });
    }

    @RequiredUIAccess
    private void extractInterface(ExtractInterfaceDialog dialog) {
        CommandProcessor.getInstance().newCommand()
            .project(myProject)
            .name(REFACTORING_NAME)
            .inWriteAction()
            .run(() -> {
                myInterfaceName = dialog.getExtractedSuperName();
                mySelectedMembers = ArrayUtil.toObjectArray(dialog.getSelectedMemberInfos(), MemberInfo.class);
                myTargetDir = dialog.getTargetDirectory();
                myJavaDocPolicy = new DocCommentPolicy(dialog.getDocCommentPolicy());
                try {
                    doRefactoring();
                }
                catch (IncorrectOperationException e) {
                    LOG.error(e);
                }
            });
    }

    @RequiredWriteAction
    private void doRefactoring() throws IncorrectOperationException {
        LocalHistoryAction a = LocalHistory.getInstance().startAction(getCommandName());
        PsiClass anInterface;
        try {
            anInterface = extractInterface(myTargetDir, myClass, myInterfaceName, mySelectedMembers, myJavaDocPolicy);
        }
        finally {
            a.finish();
        }

        if (anInterface != null) {
            SmartPsiElementPointer<PsiClass> classPointer =
                SmartPointerManager.getInstance(myProject).createSmartPsiElementPointer(myClass);
            SmartPsiElementPointer<PsiClass> interfacePointer =
                SmartPointerManager.getInstance(myProject).createSmartPsiElementPointer(anInterface);
            Runnable turnRefsToSuperRunnable = () -> ExtractClassUtil.askAndTurnRefsToSuper(myProject, classPointer, interfacePointer);
            SwingUtilities.invokeLater(turnRefsToSuperRunnable);
        }
    }

    @RequiredWriteAction
    static PsiClass extractInterface(
        PsiDirectory targetDir,
        PsiClass aClass,
        String interfaceName,
        MemberInfo[] selectedMembers,
        DocCommentPolicy javaDocPolicy
    ) throws IncorrectOperationException {
        PsiClass anInterface = JavaDirectoryService.getInstance().createInterface(targetDir, interfaceName);
        PsiJavaCodeReferenceElement ref = ExtractSuperClassUtil.createExtendingReference(anInterface, aClass, selectedMembers);
        PsiReferenceList referenceList = aClass.isInterface() ? aClass.getExtendsList() : aClass.getImplementsList();
        assert referenceList != null;
        referenceList.add(ref);
        PullUpProcessor pullUpHelper = new PullUpProcessor(aClass, anInterface, selectedMembers, javaDocPolicy);
        pullUpHelper.moveMembersToBase();
        return anInterface;
    }

    @RequiredReadAction
    private String getCommandName() {
        return RefactoringLocalize.extractInterfaceCommandName(myInterfaceName, DescriptiveNameUtil.getDescriptiveName(myClass)).get();
    }

    @Override
    public boolean isEnabledOnElements(PsiElement[] elements) {
        return elements.length == 1 && elements[0] instanceof PsiClass;
    }
}
