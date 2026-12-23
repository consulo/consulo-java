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
package com.intellij.java.impl.refactoring.introduceField;

import com.intellij.java.analysis.refactoring.IntroduceConstantHandler;
import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManagerImpl;
import com.intellij.java.impl.refactoring.util.RefactoringUtil;
import com.intellij.java.impl.refactoring.util.classMembers.ClassMemberReferencesVisitor;
import com.intellij.java.impl.refactoring.util.occurrences.ExpressionOccurrenceManager;
import com.intellij.java.impl.refactoring.util.occurrences.OccurrenceManager;
import com.intellij.java.language.impl.codeInsight.ExceptionUtil;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.dataContext.DataContext;
import consulo.document.util.TextRange;
import consulo.language.editor.highlight.HighlightManager;
import consulo.language.editor.refactoring.introduce.inplace.AbstractInplaceIntroducer;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.List;

public class IntroduceConstantHandlerImpl extends BaseExpressionToFieldHandler implements IntroduceConstantHandler {
    public static final LocalizeValue REFACTORING_NAME = RefactoringLocalize.introduceConstantTitle();
    protected InplaceIntroduceConstantPopup myInplaceIntroduceConstantPopup;

    public IntroduceConstantHandlerImpl() {
        super(true);
    }

    @Override
    protected String getHelpID() {
        return HelpID.INTRODUCE_CONSTANT;
    }

    @Override
    @RequiredUIAccess
    public void invoke(Project project, PsiExpression[] expressions) {
        for (PsiExpression expression : expressions) {
            PsiFile file = expression.getContainingFile();
            if (!CommonRefactoringUtil.checkReadOnlyStatus(project, file)) {
                return;
            }
        }
        PsiDocumentManager.getInstance(project).commitAllDocuments();
        super.invoke(project, expressions, null);
    }

    @Override
    @RequiredUIAccess
    public void invoke(Project project, Editor editor, PsiFile file, DataContext dataContext) {
        if (!CommonRefactoringUtil.checkReadOnlyStatus(project, file)) {
            return;
        }

        PsiDocumentManager.getInstance(project).commitAllDocuments();
        ElementToWorkOn.processElementToWorkOn(
            editor,
            file,
            REFACTORING_NAME.get(),
            getHelpID(),
            project,
            getElementProcessor(project, editor)
        );
    }

    @Override
    @RequiredUIAccess
    protected boolean invokeImpl(Project project, PsiLocalVariable localVariable, final Editor editor) {
        PsiElement parent = localVariable.getParent();
        if (!(parent instanceof PsiDeclarationStatement)) {
            LocalizeValue message =
                RefactoringLocalize.cannotPerformRefactoringWithReason(RefactoringLocalize.errorWrongCaretPositionLocalOrExpressionName());
            CommonRefactoringUtil.showErrorHint(project, editor, message, REFACTORING_NAME, getHelpID());
            return false;
        }
        LocalToFieldHandler localToFieldHandler = new LocalToFieldHandler(project, true) {
            @Override
            @RequiredUIAccess
            protected CompletableFuture<@Nullable Settings> showRefactoringDialogAsync(
                PsiClass aClass,
                PsiLocalVariable local,
                PsiExpression[] occurrences,
                boolean isStatic
            ) {
                return IntroduceConstantHandlerImpl.this.showRefactoringDialogAsync(
                    project,
                    editor,
                    aClass,
                    local.getInitializer(),
                    local.getType(),
                    occurrences,
                    local,
                    null
                );
            }
        };
        return localToFieldHandler.convertLocalToField(localVariable, editor);
    }

    @Override
    @RequiredUIAccess
    protected CompletableFuture<@Nullable Settings> showRefactoringDialogAsync(
        Project project,
        Editor editor,
        PsiClass parentClass,
        PsiExpression expr,
        PsiType type,
        PsiExpression[] occurrences,
        PsiElement anchorElement,
        PsiElement anchorElementIfAll
    ) {
        PsiMethod containingMethod = PsiTreeUtil.getParentOfType(expr != null ? expr : anchorElement, PsiMethod.class);

        PsiLocalVariable localVariable = null;
        if (expr instanceof PsiReferenceExpression refExpr) {
            if (refExpr.resolve() instanceof PsiLocalVariable localVar) {
                localVariable = localVar;
            }
        }
        else if (anchorElement instanceof PsiLocalVariable localVar) {
            localVariable = localVar;
        }

        String enteredName = null;
        boolean replaceAllOccurrences = true;

        AbstractInplaceIntroducer activeIntroducer = AbstractInplaceIntroducer.getActiveIntroducer(editor);
        if (activeIntroducer != null) {
            activeIntroducer.stopIntroduce(editor);
            expr = (PsiExpression) activeIntroducer.getExpr();
            localVariable = (PsiLocalVariable) activeIntroducer.getLocalVariable();
            occurrences = (PsiExpression[]) activeIntroducer.getOccurrences();
            enteredName = activeIntroducer.getInputName();
            replaceAllOccurrences = activeIntroducer.isReplaceAllOccurrences();
            type = ((InplaceIntroduceConstantPopup) activeIntroducer).getType();
        }

        for (PsiExpression occurrence : occurrences) {
            if (RefactoringUtil.isAssignmentLHS(occurrence)) {
                LocalizeValue message = RefactoringLocalize.cannotPerformRefactoringWithReason(LocalizeValue.localizeTODO(
                    "Selected expression is used for write"
                ));
                CommonRefactoringUtil.showErrorHint(project, editor, message, REFACTORING_NAME, getHelpID());
                highlightError(project, editor, occurrence);
                return CompletableFuture.completedFuture(null);
            }
        }

        if (localVariable == null) {
            PsiElement errorElement = isStaticFinalInitializer(expr);
            if (errorElement != null) {
                LocalizeValue message =
                    RefactoringLocalize.cannotPerformRefactoringWithReason(RefactoringLocalize.selectedExpressionCannotBeAConstantInitializer());
                CommonRefactoringUtil.showErrorHint(project, editor, message, REFACTORING_NAME, getHelpID());
                highlightError(project, editor, errorElement);
                return CompletableFuture.completedFuture(null);
            }
        }
        else {
            PsiExpression initializer = localVariable.getInitializer();
            if (initializer == null) {
                LocalizeValue message = RefactoringLocalize.cannotPerformRefactoringWithReason(
                    RefactoringLocalize.variableDoesNotHaveAnInitializer(localVariable.getName())
                );
                CommonRefactoringUtil.showErrorHint(project, editor, message, REFACTORING_NAME, getHelpID());
                return CompletableFuture.completedFuture(null);
            }
            PsiElement errorElement = isStaticFinalInitializer(initializer);
            if (errorElement != null) {
                LocalizeValue message = RefactoringLocalize.cannotPerformRefactoringWithReason(
                    RefactoringLocalize.initializerForVariableCannotBeAConstantInitializer(localVariable.getName()));
                CommonRefactoringUtil.showErrorHint(project, editor, message, REFACTORING_NAME, getHelpID());
                highlightError(project, editor, errorElement);
                return CompletableFuture.completedFuture(null);
            }
        }

        TypeSelectorManagerImpl typeSelectorManager = new TypeSelectorManagerImpl(project, type, containingMethod, expr, occurrences);
        if (editor != null && editor.getSettings().isVariableInplaceRenameEnabled() &&
            (expr == null || expr.isPhysical()) && activeIntroducer == null) {
            myInplaceIntroduceConstantPopup = new InplaceIntroduceConstantPopup(
                project,
                editor,
                parentClass,
                expr,
                localVariable,
                occurrences,
                typeSelectorManager,
                anchorElement,
                anchorElementIfAll,
                expr != null ? createOccurrenceManager(expr, parentClass) : null
            );
            if (myInplaceIntroduceConstantPopup.startInplaceIntroduceTemplate()) {
                return CompletableFuture.completedFuture(null);
            }
        }

        IntroduceConstantDialog dialog = new IntroduceConstantDialog(
            project,
            parentClass,
            expr,
            localVariable,
            localVariable != null,
            occurrences,
            getParentClass(),
            typeSelectorManager,
            enteredName
        );
        dialog.setReplaceAllOccurrences(replaceAllOccurrences);
        PsiExpression dialogExpr = expr;
        PsiExpression[] dialogOccurrences = occurrences;
        PsiLocalVariable dialogLocalVariable = localVariable;
        return dialog.showAndGetAsync().thenApply(ok -> {
            if (!ok) {
                return null;
            }
            return new Settings(dialog.getEnteredName(), dialogExpr, dialogOccurrences, dialog.isReplaceAllOccurrences(), true, true,
                InitializationPlace.IN_FIELD_DECLARATION, dialog.getFieldVisibility(), dialogLocalVariable,
                dialog.getSelectedType(), dialog.isDeleteVariable(), dialog.getDestinationClass(),
                dialog.isAnnotateAsNonNls(),
                dialog.introduceEnumConstant()
            );
        });
    }

    @RequiredReadAction
    private static void highlightError(Project project, Editor editor, PsiElement errorElement) {
        if (editor != null) {
            TextRange textRange = errorElement.getTextRange();
            HighlightManager.getInstance(project).addRangeHighlight(
                editor,
                textRange.getStartOffset(),
                textRange.getEndOffset(),
                EditorColors.SEARCH_RESULT_ATTRIBUTES,
                true,
                new ArrayList<>()
            );
        }
    }

    @Override
    protected LocalizeValue getRefactoringName() {
        return REFACTORING_NAME;
    }

    @Override
    public AbstractInplaceIntroducer getInplaceIntroducer() {
        return myInplaceIntroduceConstantPopup;
    }

    @Nullable
    private PsiElement isStaticFinalInitializer(PsiExpression expr) {
        PsiClass parentClass = expr != null ? getParentClass(expr) : null;
        if (parentClass == null) {
            return null;
        }
        IsStaticFinalInitializerExpression visitor = new IsStaticFinalInitializerExpression(parentClass, expr);
        expr.accept(visitor);
        return visitor.getElementReference();
    }

    @Override
    protected OccurrenceManager createOccurrenceManager(PsiExpression selectedExpr, PsiClass parentClass) {
        return new ExpressionOccurrenceManager(selectedExpr, parentClass, null);
    }

    private static class IsStaticFinalInitializerExpression extends ClassMemberReferencesVisitor {
        private PsiElement myElementReference = null;
        private final PsiExpression myInitializer;

        public IsStaticFinalInitializerExpression(PsiClass aClass, PsiExpression initializer) {
            super(aClass);
            myInitializer = initializer;
        }

        @Override
        @RequiredReadAction
        public void visitReferenceExpression(PsiReferenceExpression expression) {
            PsiElement psiElement = expression.resolve();
            if ((psiElement instanceof PsiLocalVariable || psiElement instanceof PsiParameter)
                && !PsiTreeUtil.isAncestor(myInitializer, psiElement, false)) {
                myElementReference = expression;
            }
            else {
                super.visitReferenceExpression(expression);
            }
        }

        @Override
        public void visitCallExpression(PsiCallExpression callExpression) {
            super.visitCallExpression(callExpression);
            List<PsiClassType> checkedExceptions = ExceptionUtil.getThrownCheckedExceptions(callExpression);
            if (!checkedExceptions.isEmpty()) {
                myElementReference = callExpression;
            }
        }

        @Override
        protected void visitClassMemberReferenceElement(PsiMember classMember, PsiJavaCodeReferenceElement classMemberReference) {
            if (!classMember.isStatic()) {
                myElementReference = classMemberReference;
            }
        }

        @Override
        public void visitElement(PsiElement element) {
            if (myElementReference != null) {
                return;
            }
            super.visitElement(element);
        }

        @Nullable
        public PsiElement getElementReference() {
            return myElementReference;
        }
    }

    @Override
    public PsiClass getParentClass(PsiExpression initializerExpression) {
        PsiType type = initializerExpression.getType();

        if (type != null && PsiUtil.isConstantExpression(initializerExpression)) {
            if (type instanceof PsiPrimitiveType
                || PsiType.getJavaLangString(initializerExpression.getManager(), initializerExpression.getResolveScope()).equals(type)) {
                return super.getParentClass(initializerExpression);
            }
        }

        PsiElement parent = initializerExpression.getUserData(ElementToWorkOn.PARENT);
        if (parent == null) {
            parent = initializerExpression;
        }
        PsiClass aClass = PsiTreeUtil.getParentOfType(parent, PsiClass.class);
        while (aClass != null) {
            if (aClass.isStatic()) {
                return aClass;
            }
            if (aClass.getParent() instanceof PsiJavaFile) {
                return aClass;
            }
            aClass = PsiTreeUtil.getParentOfType(aClass, PsiClass.class);
        }
        return null;
    }

    @Override
    protected boolean accept(ElementToWorkOn elementToWorkOn) {
        PsiExpression expr = elementToWorkOn.getExpression();
        if (expr != null) {
            return isStaticFinalInitializer(expr) == null;
        }
        PsiLocalVariable localVariable = elementToWorkOn.getLocalVariable();
        PsiExpression initializer = localVariable.getInitializer();
        return initializer != null && isStaticFinalInitializer(initializer) == null;
    }

    @Override
    protected boolean validClass(PsiClass parentClass, Editor editor) {
        return true;
    }
}
