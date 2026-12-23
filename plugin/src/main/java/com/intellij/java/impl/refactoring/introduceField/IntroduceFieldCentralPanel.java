/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
/*
 * Copyright 2013-2026 consulo.io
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

import com.intellij.java.impl.refactoring.ui.TypeSelectorManager;
import com.intellij.java.language.codeInsight.TestFrameworks;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.ApplicationPropertiesComponent;
import consulo.java.localize.JavaRefactoringLocalize;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiReference;
import consulo.language.psi.scope.LocalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.logging.Logger;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.StateRestoringCheckBoxWrapper;
import consulo.ui.layout.VerticalLayout;
import org.jetbrains.annotations.TestOnly;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/**
 * @author anna
 * @since 2011-03-16
 */
public abstract class IntroduceFieldCentralPanel {
    protected static final Logger LOG = Logger.getInstance(IntroduceFieldDialog.class);

    private static final String INTRODUCE_FIELD_FINAL_CHECKBOX = "introduce.final.checkbox";
    protected boolean myLastCbFinalState = ApplicationPropertiesComponent.getInstance().getBoolean(INTRODUCE_FIELD_FINAL_CHECKBOX, true);

    protected final PsiClass myParentClass;
    protected final @Nullable PsiExpression myInitializerExpression;
    protected final @Nullable PsiLocalVariable myLocalVariable;
    protected final boolean myIsCurrentMethodConstructor;
    protected final boolean myIsInvokedOnDeclaration;
    protected final boolean myWillBeDeclaredStatic;
    protected final int myOccurrencesCount;
    protected final boolean myAllowInitInMethod;
    protected final boolean myAllowInitInMethodIfAll;
    protected final TypeSelectorManager myTypeSelectorManager;

    private @Nullable CheckBox myCbReplaceAll;
    private @Nullable StateRestoringCheckBoxWrapper myCbDeleteVariable;
    private @Nullable StateRestoringCheckBoxWrapper myCbFinal;
    private boolean myHasWriteAccess;

    public IntroduceFieldCentralPanel(
        PsiClass parentClass,
        @Nullable PsiExpression initializerExpression,
        @Nullable PsiLocalVariable localVariable,
        boolean isCurrentMethodConstructor,
        boolean isInvokedOnDeclaration,
        boolean willBeDeclaredStatic,
        PsiExpression[] occurrences,
        boolean allowInitInMethod,
        boolean allowInitInMethodIfAll,
        TypeSelectorManager typeSelectorManager
    ) {
        myParentClass = parentClass;
        myInitializerExpression = initializerExpression;
        myLocalVariable = localVariable;
        myIsCurrentMethodConstructor = isCurrentMethodConstructor;
        myIsInvokedOnDeclaration = isInvokedOnDeclaration;
        myWillBeDeclaredStatic = willBeDeclaredStatic;
        myOccurrencesCount = occurrences.length;
        myHasWriteAccess = false;
        for (PsiExpression occurrence : occurrences) {
            if (PsiUtil.isAccessedForWriting(occurrence)) {
                myHasWriteAccess = true;
                break;
            }
        }
        myAllowInitInMethod = allowInitInMethod;
        myAllowInitInMethodIfAll = allowInitInMethodIfAll;
        myTypeSelectorManager = typeSelectorManager;
    }

    @RequiredReadAction
    protected boolean setEnabledInitializationPlaces(PsiElement initializerPart, PsiElement initializer) {
        return setEnabledInitializationPlaces(initializerPart, initializer, hasSetUpChoice(), this::updateInitializationPlaceModel);
    }

    /**
     * Walks the initializer for locals, parameters and fields without initializer it depends on, which leave only the
     * current method (or setUp) to initialize the field in.
     *
     * @param updateModel told whether such a field is initialized in setUp; returns whether to go on walking
     */
    @RequiredReadAction
    public static boolean setEnabledInitializationPlaces(
        PsiElement initializerPart,
        PsiElement initializer,
        boolean hasSetUpChoice,
        Predicate<Boolean> updateModel
    ) {
        if (initializerPart instanceof PsiReferenceExpression refExpr) {
            if (refExpr.getQualifierExpression() == null) {
                PsiElement refElement = refExpr.resolve();
                if (refElement == null
                    || (refElement instanceof PsiLocalVariable
                    || refElement instanceof PsiParameter
                    || (refElement instanceof PsiField field && !field.hasInitializer()))
                    && !PsiTreeUtil.isAncestor(initializer, refElement, true)) {
                    return updateModel.test(initializedInSetUp(refElement, hasSetUpChoice));
                }
            }
        }
        PsiElement[] children = initializerPart.getChildren();
        for (PsiElement child : children) {
            if (!setEnabledInitializationPlaces(child, initializer, hasSetUpChoice, updateModel)) {
                return false;
            }
        }
        return true;
    }

    @RequiredReadAction
    private static boolean initializedInSetUp(@Nullable PsiElement refElement, boolean hasSetUpChoice) {
        if (refElement instanceof PsiField field && hasSetUpChoice) {
            PsiMethod setUpMethod = TestFrameworks.getInstance().findSetUpMethod(field.getContainingClass());
            if (setUpMethod != null) {
                @RequiredReadAction
                Predicate<PsiReference> initializerSearcher = reference -> {
                    if (reference.getElement() instanceof PsiExpression expr) {
                        return !PsiUtil.isAccessedForWriting(expr);
                    }
                    return true;
                };
                if (!ReferencesSearch.search(refElement, new LocalSearchScope(setUpMethod)).forEach(initializerSearcher)) {
                    return true;
                }
            }
        }
        return false;
    }

    public abstract BaseExpressionToFieldHandler.@Nullable InitializationPlace getInitializerPlace();

    @RequiredUIAccess
    protected abstract void initializeInitializerPlace(
        @Nullable PsiExpression initializerExpression,
        BaseExpressionToFieldHandler.@Nullable InitializationPlace ourLastInitializerPlace
    );

    @RequiredUIAccess
    protected abstract Component createInitializerPlacePanel(Runnable itemListener, Runnable finalUpdater);

    @RequiredUIAccess
    public abstract void setInitializeInFieldDeclaration();

    public abstract String getFieldVisibility();

    @RequiredUIAccess
    protected void initializeControls(
        @Nullable PsiExpression initializerExpression,
        BaseExpressionToFieldHandler.@Nullable InitializationPlace ourLastInitializerPlace
    ) {
        StateRestoringCheckBoxWrapper cbFinal = myCbFinal;
        if (cbFinal != null) {
            cbFinal.setValue(cbFinal.isEnabled() && myLastCbFinalState);
        }
    }

    public boolean isReplaceAllOccurrences() {
        if (myIsInvokedOnDeclaration) {
            return true;
        }
        if (myOccurrencesCount <= 1) {
            return false;
        }
        CheckBox cbReplaceAll = myCbReplaceAll;
        return cbReplaceAll != null && cbReplaceAll.getValueOrError();
    }

    public boolean isDeleteVariable() {
        if (myIsInvokedOnDeclaration) {
            return true;
        }
        StateRestoringCheckBoxWrapper cbDeleteVariable = myCbDeleteVariable;
        return cbDeleteVariable != null && cbDeleteVariable.getValue();
    }

    public boolean isDeclareFinal() {
        StateRestoringCheckBoxWrapper cbFinal = myCbFinal;
        return cbFinal != null && cbFinal.getValue();
    }

    @RequiredUIAccess
    protected Component createCenterPanel() {
        Runnable itemListener = () -> {
            if (myCbReplaceAll != null && myAllowInitInMethod) {
                updateInitializerSelection();
            }
            if (shouldUpdateTypeSelector()) {
                updateTypeSelector();
            }
        };
        Runnable finalUpdater = this::updateCbFinal;
        Component initializerPlacePanel = createInitializerPlacePanel(itemListener, finalUpdater);
        Component checkboxes = appendCheckboxes(itemListener);
        Component panel = composeWholePanel(initializerPlacePanel, checkboxes);

        updateTypeSelector();
        updateCbFinal();
        return panel;
    }

    @RequiredUIAccess
    protected abstract Component composeWholePanel(Component initializerPlacePanel, Component checkboxPanel);

    @RequiredUIAccess
    protected void updateInitializerSelection() {
    }

    protected boolean shouldUpdateTypeSelector() {
        return true;
    }

    @RequiredUIAccess
    protected Component appendCheckboxes(Runnable itemListener) {
        VerticalLayout panel = VerticalLayout.create();
        StateRestoringCheckBoxWrapper cbFinal = new StateRestoringCheckBoxWrapper(JavaRefactoringLocalize.declareFinal());
        cbFinal.addValueListener(event -> itemListener.run());
        myCbFinal = cbFinal;
        panel.add(cbFinal.getComponent());
        appendOccurrences(itemListener, panel);

        if (myLocalVariable != null) {
            StateRestoringCheckBoxWrapper cbDeleteVariable =
                new StateRestoringCheckBoxWrapper(RefactoringLocalize.deleteVariableDeclaration());
            if (myCbReplaceAll != null) {
                cbDeleteVariable.getComponent().paddingBuilder().leftSet(Space.LARGE).apply();
            }
            myCbDeleteVariable = cbDeleteVariable;
            panel.add(cbDeleteVariable.getComponent());
            CheckBox cbReplaceAll = myCbReplaceAll;
            if (myIsInvokedOnDeclaration) {
                cbDeleteVariable.getComponent().setEnabled(false);
                cbDeleteVariable.setValue(true);
            }
            else if (cbReplaceAll != null) {
                updateCbDeleteVariable();
                cbReplaceAll.addValueListener(event -> updateCbDeleteVariable());
            }
        }
        return panel;
    }

    @RequiredUIAccess
    public void appendOccurrences(Runnable itemListener, VerticalLayout panel) {
        if (myOccurrencesCount > 1) {
            CheckBox cbReplaceAll = CheckBox.create(RefactoringLocalize.replaceAllOccurrencesOfExpression0Occurrences(myOccurrencesCount));
            cbReplaceAll.setFocusable(false);
            myCbReplaceAll = cbReplaceAll;
            panel.add(cbReplaceAll);
            cbReplaceAll.addValueListener(event -> itemListener.run());
            if (myIsInvokedOnDeclaration) {
                cbReplaceAll.setEnabled(false);
                cbReplaceAll.setValue(true);
            }
        }
    }

    private void updateTypeSelector() {
        CheckBox cbReplaceAll = myCbReplaceAll;
        if (cbReplaceAll != null) {
            myTypeSelectorManager.setAllOccurrences(cbReplaceAll.getValueOrError());
        }
        else {
            myTypeSelectorManager.setAllOccurrences(false);
        }
    }

    @RequiredUIAccess
    private void updateCbDeleteVariable() {
        CheckBox cbReplaceAll = myCbReplaceAll;
        StateRestoringCheckBoxWrapper cbDeleteVariable = myCbDeleteVariable;
        if (cbReplaceAll == null || cbDeleteVariable == null) {
            return;
        }
        if (!cbReplaceAll.getValueOrError()) {
            cbDeleteVariable.makeUnselectable(false);
        }
        else {
            cbDeleteVariable.makeSelectable();
        }
    }

    @RequiredUIAccess
    protected void updateCbFinal() {
        StateRestoringCheckBoxWrapper cbFinal = myCbFinal;
        if (cbFinal == null) {
            return;
        }
        if (!allowFinal()) {
            cbFinal.makeUnselectable(false);
        }
        else {
            cbFinal.makeSelectable();
        }
    }

    protected boolean allowFinal() {
        if (myHasWriteAccess && isReplaceAllOccurrences()) {
            return false;
        }
        return true;
    }

    public void addOccurrenceListener(@RequiredUIAccess Runnable itemListener) {
        CheckBox cbReplaceAll = myCbReplaceAll;
        if (cbReplaceAll != null) {
            cbReplaceAll.addValueListener(event -> itemListener.run());
        }
    }

    @RequiredUIAccess
    public void setReplaceAllOccurrences(boolean replaceAllOccurrences) {
        CheckBox cbReplaceAll = myCbReplaceAll;
        if (cbReplaceAll != null) {
            cbReplaceAll.setValue(replaceAllOccurrences);
        }
    }

    @TestOnly
    @RequiredUIAccess
    public void setCreateFinal(boolean createFinal) {
        StateRestoringCheckBoxWrapper cbFinal = myCbFinal;
        if (cbFinal != null) {
            cbFinal.setValue(createFinal);
            cbFinal.getComponent().setEnabled(true);
        }
    }

    @RequiredUIAccess
    protected void enableFinal(boolean enable) {
        StateRestoringCheckBoxWrapper cbFinal = myCbFinal;
        if (cbFinal != null) {
            cbFinal.getComponent().setEnabled(enable);
        }
    }

    public void saveFinalState() {
        StateRestoringCheckBoxWrapper cbFinal = myCbFinal;
        if (cbFinal != null && cbFinal.isEnabled()) {
            myLastCbFinalState = cbFinal.getValue();
            ApplicationPropertiesComponent.getInstance().setValue(INTRODUCE_FIELD_FINAL_CHECKBOX, String.valueOf(myLastCbFinalState));
        }
    }

    protected abstract boolean updateInitializationPlaceModel(boolean initializedInsetup);

    protected abstract boolean hasSetUpChoice();
}
