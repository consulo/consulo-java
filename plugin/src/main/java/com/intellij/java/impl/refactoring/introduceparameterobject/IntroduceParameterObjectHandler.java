// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.java.impl.refactoring.introduceparameterobject;

import com.intellij.java.impl.ide.util.SuperMethodWarningUtil;
import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiMethodCallExpression;
import com.intellij.java.language.psi.PsiParameter;
import com.intellij.java.language.psi.PsiParameterList;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.codeEditor.ScrollType;
import consulo.dataContext.DataContext;
import consulo.java.localize.JavaRefactoringLocalize;
import consulo.language.editor.refactoring.action.RefactoringActionHandler;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.psi.PsiCompiledElement;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.Set;

public class IntroduceParameterObjectHandler implements RefactoringActionHandler {
    private static final Logger LOG = Logger.getInstance(IntroduceParameterObjectHandler.class);

    @Override
    @RequiredUIAccess
    public void invoke(Project project, Editor editor, PsiFile file, DataContext dataContext) {
        editor.getScrollingModel().scrollToCaret(ScrollType.MAKE_VISIBLE);
        PsiElement element = dataContext.getData(PsiElement.KEY);
        PsiMethod selectedMethod = null;
        Set<PsiParameter> selectedParameters = Set.of();
        if (element instanceof PsiMethod method) {
            selectedMethod = method;
        }
        else if (element instanceof PsiParameter parameter && parameter.getDeclarationScope() instanceof PsiMethod methodScope) {
            selectedMethod = methodScope;
            selectedParameters = Set.of(parameter);
        }
        else {
            PsiElement elementAt = file.findElementAt(editor.getCaretModel().getOffset());
            PsiMethodCallExpression methodCallExpression = PsiTreeUtil.getParentOfType(elementAt, PsiMethodCallExpression.class);
            if (methodCallExpression != null) {
                selectedMethod = methodCallExpression.resolveMethod();
            }
            else {
                PsiParameterList parameterList = PsiTreeUtil.getParentOfType(elementAt, PsiParameterList.class);
                if (parameterList != null && parameterList.getParent() instanceof PsiMethod method) {
                    selectedMethod = method;
                }
            }
        }
        if (selectedMethod == null) {
            LocalizeValue message = RefactoringLocalize.cannotPerformRefactoringWithReason(
                JavaRefactoringLocalize.theCaretShouldBePositionedWithinAMethodDeclarationToBeRefactored()
            );
            CommonRefactoringUtil.showErrorHint(project, editor, message, getRefactoringName(), HelpID.IntroduceParameterObject);
            return;
        }
        invoke(project, editor, selectedMethod, selectedParameters);
    }

    @Override
    @RequiredUIAccess
    public void invoke(Project project, PsiElement[] elements, DataContext dataContext) {
        if (elements.length != 1) {
            return;
        }
        PsiMethod method = PsiTreeUtil.getParentOfType(elements[0], PsiMethod.class, false);
        if (method == null) {
            return;
        }
        Editor editor = dataContext.getData(Editor.KEY);
        invoke(project, editor, method, Set.of());
    }

    @RequiredUIAccess
    private static void invoke(Project project, @Nullable Editor editor, PsiMethod selectedMethod, Set<PsiParameter> selectedParameters) {
        SuperMethodWarningUtil.checkSuperMethodAsync(selectedMethod, RefactoringLocalize.toRefactor()).whenComplete((newMethod, error) -> {
            if (error != null) {
                LOG.error(error);
                return;
            }
            if (newMethod == null) {
                return;
            }
            LocalizeValue message = getErrorMessage(newMethod);
            if (message != null) {
                CommonRefactoringUtil.showErrorHint(project, editor, message, getRefactoringName(), HelpID.IntroduceParameterObject);
                return;
            }
            if (!CommonRefactoringUtil.checkReadOnlyStatus(project, newMethod)) {
                return;
            }

            new IntroduceParameterObjectDialog(newMethod, selectedParameters).showAsync();
        });
    }

    @RequiredReadAction
    private static @Nullable LocalizeValue getErrorMessage(PsiMethod newMethod) {
        PsiParameter[] parameters = newMethod.getParameterList().getParameters();
        if (parameters.length == 0) {
            return RefactoringLocalize.cannotPerformRefactoringWithReason(JavaRefactoringLocalize.methodSelectedHasNoParameters());
        }
        if (newMethod instanceof PsiCompiledElement) {
            return RefactoringLocalize.cannotPerformRefactoringWithReason(
                JavaRefactoringLocalize.theSelectedMethodCannotBeWrappedBecauseItIsDefinedInANonProjectClass()
            );
        }
        return null;
    }

    private static LocalizeValue getRefactoringName() {
        return JavaRefactoringLocalize.introduceParameterObject();
    }
}
