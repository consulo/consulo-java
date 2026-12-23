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
package com.intellij.java.impl.refactoring.introduceParameter;

import com.intellij.java.impl.codeInsight.CodeInsightUtil;
import com.intellij.java.impl.codeInsight.completion.JavaCompletionUtil;
import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.IntroduceHandlerBase;
import com.intellij.java.impl.refactoring.IntroduceParameterRefactoring;
import com.intellij.java.impl.refactoring.introduceField.ElementToWorkOn;
import com.intellij.java.impl.refactoring.ui.MethodCellRenderer;
import com.intellij.java.impl.refactoring.ui.NameSuggestionsGenerator;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManagerImpl;
import com.intellij.java.impl.refactoring.util.RefactoringUtil;
import com.intellij.java.impl.refactoring.util.occurrences.ExpressionOccurrenceManager;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import consulo.codeEditor.Editor;
import consulo.codeEditor.ScrollType;
import consulo.dataContext.DataContext;
import consulo.java.localize.JavaRefactoringLocalize;
import consulo.language.editor.refactoring.introduce.IntroduceScopeChooserPopup;
import consulo.language.editor.refactoring.introduce.inplace.AbstractInplaceIntroducer;
import consulo.language.editor.refactoring.introduce.inplace.OccurrencesChooser;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.SuggestedNameInfo;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.ChooseItemsDialogDescriptor;
import consulo.usage.UsageInfo;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.primitive.ints.IntList;
import consulo.util.collection.primitive.ints.IntLists;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * @author dsl
 * @since 2002-05-06
 */
public class IntroduceParameterHandler extends IntroduceHandlerBase {
    private static final Logger LOG = Logger.getInstance(IntroduceParameterHandler.class);
    static final LocalizeValue REFACTORING_NAME = RefactoringLocalize.introduceParameterTitle();
    private InplaceIntroduceParameterPopup myInplaceIntroduceParameterPopup;

    @Override
    @RequiredUIAccess
    public void invoke(final Project project, final Editor editor, PsiFile file, DataContext dataContext) {
        PsiDocumentManager.getInstance(project).commitAllDocuments();
        editor.getScrollingModel().scrollToCaret(ScrollType.MAKE_VISIBLE);
        ElementToWorkOn.processElementToWorkOn(
            editor,
            file,
            REFACTORING_NAME.get(),
            HelpID.INTRODUCE_PARAMETER,
            project,
            new ElementToWorkOn.ElementsProcessor<>() {
                @Override
                public boolean accept(ElementToWorkOn el) {
                    return true;
                }

                @Override
                @RequiredUIAccess
                public void pass(ElementToWorkOn elementToWorkOn) {
                    if (elementToWorkOn == null) {
                        return;
                    }

                    PsiExpression expr = elementToWorkOn.getExpression();
                    PsiLocalVariable localVar = elementToWorkOn.getLocalVariable();
                    boolean isInvokedOnDeclaration = elementToWorkOn.isInvokedOnDeclaration();

                    invoke(editor, project, expr, localVar, isInvokedOnDeclaration);
                }
            }
        );
    }

    @Override
    @RequiredUIAccess
    protected boolean invokeImpl(Project project, PsiExpression tempExpr, Editor editor) {
        return invoke(editor, project, tempExpr, null, false);
    }

    @Override
    @RequiredUIAccess
    protected boolean invokeImpl(Project project, PsiLocalVariable localVariable, Editor editor) {
        return invoke(editor, project, null, localVariable, true);
    }

    @RequiredUIAccess
    private boolean invoke(
        Editor editor,
        Project project,
        PsiExpression expr,
        PsiLocalVariable localVar,
        boolean invokedOnDeclaration
    ) {
        LOG.assertTrue(!PsiDocumentManager.getInstance(project).hasUncommitedDocuments());
        PsiMethod method;
        if (expr != null) {
            method = Util.getContainingMethod(expr);
        }
        else {
            method = Util.getContainingMethod(localVar);
        }

        if (LOG.isDebugEnabled()) {
            LOG.debug("expression:" + expr);
        }

        if (expr == null && localVar == null) {
            LocalizeValue message =
                RefactoringLocalize.cannotPerformRefactoringWithReason(RefactoringLocalize.selectedBlockShouldRepresentAnExpression());
            showErrorMessage(project, message, editor);
            return false;
        }

        if (localVar != null) {
            PsiElement parent = localVar.getParent();
            if (!(parent instanceof PsiDeclarationStatement)) {
                LocalizeValue message = RefactoringLocalize.cannotPerformRefactoringWithReason(
                    RefactoringLocalize.errorWrongCaretPositionLocalOrExpressionName()
                );
                showErrorMessage(project, message, editor);
                return false;
            }
        }

        if (method == null) {
            LocalizeValue message = RefactoringLocalize.cannotPerformRefactoringWithReason(
                RefactoringLocalize.isNotSupportedInTheCurrentContext(REFACTORING_NAME)
            );
            showErrorMessage(project, message, editor);
            return false;
        }

        if (!CommonRefactoringUtil.checkReadOnlyStatus(project, method)) {
            return false;
        }

        PsiType typeByExpression = invokedOnDeclaration ? null : RefactoringUtil.getTypeByExpressionWithExpectedType(expr);
        if (!invokedOnDeclaration && (typeByExpression == null || LambdaUtil.notInferredType(typeByExpression))) {
            LocalizeValue message =
                RefactoringLocalize.cannotPerformRefactoringWithReason(RefactoringLocalize.typeOfTheSelectedExpressionCannotBeDetermined());
            showErrorMessage(project, message, editor);
            return false;
        }

        if (!invokedOnDeclaration && PsiType.VOID.equals(typeByExpression)) {
            LocalizeValue message =
                RefactoringLocalize.cannotPerformRefactoringWithReason(RefactoringLocalize.selectedExpressionHasVoidType());
            showErrorMessage(project, message, editor);
            return false;
        }

        List<PsiMethod> validEnclosingMethods = getEnclosingMethods(method);
        if (validEnclosingMethods.isEmpty()) {
            return false;
        }
        Introducer introducer = new Introducer(project, expr, localVar, editor);
        boolean unitTestMode = project.getApplication().isUnitTestMode();
        if (validEnclosingMethods.size() == 1 || unitTestMode) {
            PsiMethod methodToIntroduceParameterTo = validEnclosingMethods.get(0);
            if (methodToIntroduceParameterTo.findDeepestSuperMethod() == null || unitTestMode) {
                introducer.introduceParameter(methodToIntroduceParameterTo, methodToIntroduceParameterTo);
                return true;
            }
        }

        chooseMethodToIntroduceParameter(editor, validEnclosingMethods, introducer);

        return true;
    }

    @RequiredUIAccess
    private void chooseMethodToIntroduceParameter(
        Editor editor,
        List<PsiMethod> validEnclosingMethods,
        Introducer introducer
    ) {
        AbstractInplaceIntroducer inplaceIntroducer = AbstractInplaceIntroducer.getActiveIntroducer(editor);
        if (inplaceIntroducer instanceof InplaceIntroduceParameterPopup) {
            InplaceIntroduceParameterPopup introduceParameterPopup = (InplaceIntroduceParameterPopup) inplaceIntroducer;
            introducer.introduceParameter(
                introduceParameterPopup.getMethodToIntroduceParameter(),
                introduceParameterPopup.getMethodToSearchFor()
            );
            return;
        }
        IntroduceScopeChooserPopup.create(editor, validEnclosingMethods)
            .title(RefactoringLocalize.refactoringIntroduceParameterPopupTitle())
            .renderer(MethodCellRenderer::render)
            .highlightRange(method -> {
                PsiIdentifier nameIdentifier = method.getNameIdentifier();
                return nameIdentifier == null ? null : nameIdentifier.getTextRange();
            })
            .checkBox(
                method -> JavaRefactoringLocalize.introduceParameterSuperMethodCheckbox(),
                method -> method.findDeepestSuperMethod() != null
            )
            .show((methodToSearchIn, superMethod) -> {
                PsiMethod methodToSearchFor = superMethod ? methodToSearchIn.findDeepestSuperMethod() : methodToSearchIn;
                introducer.introduceParameter(methodToSearchIn, methodToSearchFor);
            });
    }

    protected static NameSuggestionsGenerator createNameSuggestionGenerator(
        PsiExpression expr,
        String propName,
        Project project,
        String enteredName
    ) {
        return type -> {
            JavaCodeStyleManager codeStyleManager = JavaCodeStyleManager.getInstance(project);
            SuggestedNameInfo info = codeStyleManager.suggestVariableName(
                VariableKind.PARAMETER,
                propName,
                expr != null && expr.isValid() ? expr : null,
                type
            );
            if (expr != null && expr.isValid()) {
                info = codeStyleManager.suggestUniqueVariableName(info, expr, true);
            }
            String[] strings = AbstractJavaInplaceIntroducer.appendUnresolvedExprName(
                JavaCompletionUtil.completeVariableNameForRefactoring(codeStyleManager, type, VariableKind.LOCAL_VARIABLE, info),
                expr
            );
            return new SuggestedNameInfo.Delegate(
                enteredName != null ? ArrayUtil.mergeArrays(new String[]{enteredName}, strings) : strings,
                info
            );
        };
    }

    @RequiredUIAccess
    private static void showErrorMessage(Project project, LocalizeValue message, Editor editor) {
        CommonRefactoringUtil.showErrorHint(project, editor, message, REFACTORING_NAME, HelpID.INTRODUCE_PARAMETER);
    }

    @Override
    public void invoke(Project project, PsiElement[] elements, DataContext dataContext) {
        // Never called
        /* do nothing */
    }

    public static List<PsiMethod> getEnclosingMethods(PsiMethod nearest) {
        List<PsiMethod> enclosingMethods = new ArrayList<>();
        enclosingMethods.add(nearest);
        PsiMethod method = nearest;
        while (true) {
            method = PsiTreeUtil.getParentOfType(method, PsiMethod.class, true);
            if (method == null) {
                break;
            }
            enclosingMethods.add(method);
        }
        if (enclosingMethods.size() > 1) {
            List<PsiMethod> methodsNotImplementingLibraryInterfaces = new ArrayList<>();
            for (PsiMethod enclosing : enclosingMethods) {
                PsiMethod[] superMethods = enclosing.findDeepestSuperMethods();
                boolean libraryInterfaceMethod = false;
                for (PsiMethod superMethod : superMethods) {
                    libraryInterfaceMethod |= isLibraryInterfaceMethod(superMethod);
                }
                if (!libraryInterfaceMethod) {
                    methodsNotImplementingLibraryInterfaces.add(enclosing);
                }
            }
            if (methodsNotImplementingLibraryInterfaces.size() > 0) {
                return methodsNotImplementingLibraryInterfaces;
            }
        }
        return enclosingMethods;
    }

    /**
     * Lets the user choose among the enclosing methods the parameter may go to.
     *
     * @return the chosen method, completed on the UI thread, or null when the user cancelled
     */
    @RequiredUIAccess
    public static CompletableFuture<@Nullable PsiMethod> chooseEnclosingMethodAsync(PsiMethod method) {
        List<PsiMethod> validEnclosingMethods = getEnclosingMethods(method);
        if (validEnclosingMethods.size() > 1 && !method.getApplication().isUnitTestMode()) {
            UIAccess uiAccess = UIAccess.current();
            return ChooseItemsDialogDescriptor.showAsync(
                    null,
                    RefactoringLocalize.introduceParameterTitle(),
                    RefactoringLocalize.introduceParameterToMethod(),
                    validEnclosingMethods,
                    MethodCellRenderer::render,
                    false,
                    List.of(validEnclosingMethods.get(0))
                )
                .handleAsync((chosen, error) -> error != null || chosen.isEmpty() ? null : chosen.get(0), uiAccess);
        }
        if (validEnclosingMethods.size() == 1) {
            return CompletableFuture.completedFuture(validEnclosingMethods.get(0));
        }
        return CompletableFuture.completedFuture(method);
    }

    private static boolean isLibraryInterfaceMethod(PsiMethod method) {
        return method.isAbstract() && !method.getManager().isInProject(method);
    }

    private class Introducer {
        private final Project myProject;

        private PsiExpression myExpr;
        private PsiLocalVariable myLocalVar;
        private final Editor myEditor;

        public Introducer(
            Project project,
            PsiExpression expr,
            PsiLocalVariable localVar,
            Editor editor
        ) {
            myProject = project;
            myExpr = expr;
            myLocalVar = localVar;
            myEditor = editor;
        }

        @RequiredUIAccess
        public void introduceParameter(PsiMethod method, PsiMethod methodToSearchFor) {
            if (!CommonRefactoringUtil.checkReadOnlyStatus(myProject, methodToSearchFor)) {
                return;
            }

            PsiExpression[] occurrences = myExpr != null
                ? new ExpressionOccurrenceManager(myExpr, method, null).findExpressionOccurrences()
                // local variable
                : CodeInsightUtil.findReferenceExpressions(method, myLocalVar);

            PsiExpression expr = myExpr;
            if (expr != null && myEditor != null && AbstractInplaceIntroducer.getActiveIntroducer(myEditor) == null) {
                OccurrencesChooser.<PsiExpression>simpleChooser(myEditor).showChooser(
                    expr,
                    Arrays.asList(occurrences),
                    choice -> introduceParameter(
                        method,
                        methodToSearchFor,
                        choice.isAll() ? occurrences : new PsiExpression[]{expr},
                        choice
                    )
                );
            }
            else {
                introduceParameter(method, methodToSearchFor, occurrences, OccurrencesChooser.ReplaceChoice.ALL);
            }
        }

        @RequiredUIAccess
        private void introduceParameter(
            PsiMethod method,
            PsiMethod methodToSearchFor,
            PsiExpression[] occurrences,
            OccurrencesChooser.ReplaceChoice replaceChoice
        ) {
            String enteredName = null;
            boolean replaceAllOccurrences = replaceChoice.isAll();
            boolean delegate = false;
            PsiType initializerType = IntroduceParameterProcessor.getInitializerType(null, myExpr, myLocalVar);

            AbstractInplaceIntroducer activeIntroducer = AbstractInplaceIntroducer.getActiveIntroducer(myEditor);
            if (activeIntroducer != null) {
                activeIntroducer.stopIntroduce(myEditor);
                myExpr = (PsiExpression) activeIntroducer.getExpr();
                myLocalVar = (PsiLocalVariable) activeIntroducer.getLocalVariable();
                occurrences = (PsiExpression[]) activeIntroducer.getOccurrences();
                enteredName = activeIntroducer.getInputName();
                replaceAllOccurrences = activeIntroducer.isReplaceAllOccurrences();
                delegate = ((InplaceIntroduceParameterPopup) activeIntroducer).isGenerateDelegate();
                initializerType = ((AbstractJavaInplaceIntroducer) activeIntroducer).getType();
            }

            boolean mustBeFinal = false;
            for (PsiExpression occurrence : occurrences) {
                if (PsiTreeUtil.getParentOfType(occurrence, PsiClass.class, PsiMethod.class) != method) {
                    mustBeFinal = true;
                    break;
                }
            }

            List<UsageInfo> localVars = new ArrayList<>();
            List<UsageInfo> classMemberRefs = new ArrayList<>();
            List<UsageInfo> params = new ArrayList<>();

            if (myExpr != null) {
                Util.analyzeExpression(myExpr, localVars, classMemberRefs, params);
            }

            String propName = myLocalVar != null
                ? JavaCodeStyleManager.getInstance(myProject).variableNameToPropertyName(myLocalVar.getName(), VariableKind.LOCAL_VARIABLE)
                : null;

            boolean isInplaceAvailableOnDataContext = myEditor != null && myEditor.getSettings().isVariableInplaceRenameEnabled();

            if (myExpr != null) {
                isInplaceAvailableOnDataContext &= myExpr.isPhysical();
            }

            if (isInplaceAvailableOnDataContext && activeIntroducer == null) {
                myInplaceIntroduceParameterPopup = new InplaceIntroduceParameterPopup(
                    myProject,
                    myEditor,
                    createTypeSelectorManager(occurrences, initializerType),
                    myExpr,
                    myLocalVar,
                    method,
                    methodToSearchFor,
                    occurrences,
                    getParamsToRemove(method, occurrences),
                    mustBeFinal,
                    replaceAllOccurrences ? OccurrencesChooser.ReplaceChoice.ALL : OccurrencesChooser.ReplaceChoice.NO
                );
                if (myInplaceIntroduceParameterPopup.startInplaceIntroduceTemplate()) {
                    return;
                }
            }
            if (myProject.getApplication().isUnitTestMode()) {
                String parameterName = "anObject";
                boolean isDeleteLocalVariable = true;
                PsiExpression initializer = myLocalVar != null && myExpr == null ? myLocalVar.getInitializer() : myExpr;
                new IntroduceParameterProcessor(
                    myProject,
                    method,
                    methodToSearchFor,
                    initializer,
                    myExpr,
                    myLocalVar,
                    isDeleteLocalVariable,
                    parameterName,
                    replaceAllOccurrences,
                    IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_NONE,
                    mustBeFinal,
                    false,
                    null,
                    getParamsToRemove(method, occurrences)
                ).run();
            }
            else {
                if (myEditor != null) {
                    RefactoringUtil.highlightAllOccurrences(myProject, occurrences, myEditor);
                }
                IntroduceParameterDialog dialog =
                    new IntroduceParameterDialog(
                        myProject,
                        classMemberRefs,
                        occurrences,
                        myLocalVar,
                        myExpr,
                        createNameSuggestionGenerator(myExpr, propName, myProject, enteredName),
                        createTypeSelectorManager(occurrences, initializerType),
                        methodToSearchFor,
                        method,
                        getParamsToRemove(method, occurrences),
                        mustBeFinal
                    );
                dialog.setReplaceAllOccurrences(replaceAllOccurrences);
                dialog.setGenerateDelegate(delegate);
                UIAccess uiAccess = UIAccess.current();
                dialog.showAsync().whenCompleteAsync((value, error) -> {
                    if (myEditor != null) {
                        myEditor.getSelectionModel().removeSelection();
                    }
                }, uiAccess);
            }
        }

        private TypeSelectorManagerImpl createTypeSelectorManager(PsiExpression[] occurrences, PsiType initializerType) {
            return myExpr != null
                ? new TypeSelectorManagerImpl(myProject, initializerType, myExpr, occurrences)
                : new TypeSelectorManagerImpl(myProject, initializerType, occurrences);
        }

        private IntList getParamsToRemove(PsiMethod method, PsiExpression[] occurrences) {
            PsiExpression expressionToRemoveParamFrom = myExpr;
            if (myExpr == null) {
                expressionToRemoveParamFrom = myLocalVar.getInitializer();
            }
            return expressionToRemoveParamFrom == null
                ? IntLists.newArrayList()
                : Util.findParametersToRemove(method, expressionToRemoveParamFrom, occurrences);
        }
    }

    @Override
    public AbstractInplaceIntroducer getInplaceIntroducer() {
        return myInplaceIntroduceParameterPopup;
    }
}
