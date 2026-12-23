/*
 * Copyright 2000-2012 JetBrains s.r.o.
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

import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManager;
import com.intellij.java.language.codeInsight.TestFrameworks;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.disposer.Disposable;
import consulo.java.localize.JavaLocalize;
import consulo.language.editor.refactoring.introduce.inplace.KeyboardComboSwitcher;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.DumbService;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * User: anna
 * Date: 4/8/11
 */
public class IntroduceFieldPopupPanel extends IntroduceFieldCentralPanel {
    private @Nullable ComboBox<BaseExpressionToFieldHandler.InitializationPlace> myInitializerCombo;
    private final MutableFlatDataModel<BaseExpressionToFieldHandler.InitializationPlace> myInitialisersPlaceModel =
        FlatDataModel.<BaseExpressionToFieldHandler.InitializationPlace>of(List.of());

    public IntroduceFieldPopupPanel(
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
        super(
            parentClass,
            initializerExpression,
            localVariable,
            isCurrentMethodConstructor,
            isInvokedOnDeclaration,
            willBeDeclaredStatic,
            occurrences,
            allowInitInMethod,
            allowInitInMethodIfAll,
            typeSelectorManager
        );
    }

    @Override
    @RequiredUIAccess
    @RequiredReadAction
    protected void initializeInitializerPlace(
        @Nullable PsiExpression initializerExpression,
        BaseExpressionToFieldHandler.@Nullable InitializationPlace ourLastInitializerPlace
    ) {
        if (initializerExpression != null) {
            setEnabledInitializationPlaces(initializerExpression, initializerExpression);
            if (!myAllowInitInMethod) {
                removeInitializerPlace(BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD);
            }
            boolean inOnlyConstructor = myIsCurrentMethodConstructor && myParentClass.getConstructors().length == 1;
            if (myWillBeDeclaredStatic || inOnlyConstructor) {
                removeInitializerPlace(BaseExpressionToFieldHandler.InitializationPlace.IN_CONSTRUCTOR);
            }
        }
        else {
            myInitialisersPlaceModel.removeAll();
        }
    }

    /**
     * Chooses where the field is initialized once the popup is shown: the place it was initialized in the last time,
     * when it can be initialized there. Finding the setUp method of a test may take a while, so it is done off the UI
     * thread.
     */
    void setupSelection(Disposable disposable) {
        boolean canBeInitializedInField =
            myInitialisersPlaceModel.indexOf(BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION) > -1;
        boolean canBeInitializedInConstructor =
            myInitialisersPlaceModel.indexOf(BaseExpressionToFieldHandler.InitializationPlace.IN_CONSTRUCTOR) > -1;
        int canBeInitializedInCurrentMethod =
            myInitialisersPlaceModel.indexOf(BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD);
        boolean hasSetUpChoice = hasSetUpChoice();

        ReadAction.nonBlocking(() -> getSelection(
                IntroduceFieldDialog.ourLastInitializerPlace,
                hasSetUpChoice,
                canBeInitializedInField,
                canBeInitializedInConstructor,
                canBeInitializedInCurrentMethod
            ))
            .finishOnUiThread(Application::getAnyModalityState, this::selectInitializerPlace)
            .expireWith(disposable)
            .submit(AppExecutorUtil.getAppExecutorService());
    }

    @RequiredReadAction
    private BaseExpressionToFieldHandler.InitializationPlace getSelection(
        BaseExpressionToFieldHandler.@Nullable InitializationPlace ourLastInitializerPlace,
        boolean hasSetUpChoice,
        boolean canBeInitializedInField,
        boolean canBeInitializedInConstructor,
        int canBeInitializedInCurrentMethod
    ) {
        PsiMethod setUpMethod = TestFrameworks.getInstance().findSetUpMethod(myParentClass);
        if (ourLastInitializerPlace == BaseExpressionToFieldHandler.InitializationPlace.IN_SETUP_METHOD
            && hasSetUpChoice
            && (myInitializerExpression != null && PsiTreeUtil.isAncestor(setUpMethod, myInitializerExpression, false)
            || TestFrameworks.getInstance().isTestClass(myParentClass))) {
            return BaseExpressionToFieldHandler.InitializationPlace.IN_SETUP_METHOD;
        }
        else if (ourLastInitializerPlace == BaseExpressionToFieldHandler.InitializationPlace.IN_CONSTRUCTOR
            && canBeInitializedInConstructor && myParentClass.getConstructors().length > 0) {
            return BaseExpressionToFieldHandler.InitializationPlace.IN_CONSTRUCTOR;
        }
        else if (ourLastInitializerPlace == BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION
            && canBeInitializedInField) {
            return BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION;
        }
        else if (canBeInitializedInCurrentMethod > -1) {
            return BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD;
        }
        else if (canBeInitializedInField) {
            return BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION;
        }
        else {
            return BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD;
        }
    }

    /**
     * The combo box only offers the places in its model, so a place which is not among them leaves the choice as it is.
     */
    @RequiredUIAccess
    private void selectInitializerPlace(BaseExpressionToFieldHandler.InitializationPlace place) {
        ComboBox<BaseExpressionToFieldHandler.InitializationPlace> initializerCombo = myInitializerCombo;
        if (initializerCombo != null && myInitialisersPlaceModel.indexOf(place) > -1) {
            initializerCombo.setValue(place);
        }
    }

    /**
     * Takes the place out of the model; a combo box which showed it shows the first place left.
     */
    @RequiredUIAccess
    private void removeInitializerPlace(BaseExpressionToFieldHandler.InitializationPlace place) {
        if (myInitialisersPlaceModel.indexOf(place) < 0) {
            return;
        }
        myInitialisersPlaceModel.remove(place);
        ComboBox<BaseExpressionToFieldHandler.InitializationPlace> initializerCombo = myInitializerCombo;
        if (initializerCombo != null) {
            BaseExpressionToFieldHandler.InitializationPlace selected = initializerCombo.getValue();
            if (selected == null || myInitialisersPlaceModel.indexOf(selected) < 0) {
                initializerCombo.selectFirst();
            }
        }
    }

    @Override
    @RequiredUIAccess
    protected void initializeControls(
        @Nullable PsiExpression initializerExpression,
        BaseExpressionToFieldHandler.@Nullable InitializationPlace ourLastInitializerPlace
    ) {
    }

    @Override
    public boolean isDeclareFinal() {
        return myLastCbFinalState && allowFinal();
    }

    @Override
    public BaseExpressionToFieldHandler.@Nullable InitializationPlace getInitializerPlace() {
        ComboBox<BaseExpressionToFieldHandler.InitializationPlace> initializerCombo = myInitializerCombo;
        if (initializerCombo != null) {
            return initializerCombo.getValue();
        }
        return myInitialisersPlaceModel.getSize() > 0 ? myInitialisersPlaceModel.get(0) : null;
    }

    @Override
    public String getFieldVisibility() {
        String visibility = JavaRefactoringSettings.getInstance().INTRODUCE_FIELD_VISIBILITY;
        if (visibility == null) {
            visibility = PsiModifier.PRIVATE;
        }
        return visibility;
    }

    @Override
    @RequiredUIAccess
    @RequiredReadAction
    protected Component createInitializerPlacePanel(Runnable itemListener, Runnable finalUpdater) {
        HorizontalLayout groupPanel = HorizontalLayout.create(Space.SMALL);

        myInitialisersPlaceModel.add(BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD);
        myInitialisersPlaceModel.add(BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION);
        myInitialisersPlaceModel.add(BaseExpressionToFieldHandler.InitializationPlace.IN_CONSTRUCTOR);
        if (!DumbService.isDumb(myParentClass.getProject()) && TestFrameworks.getInstance().isTestClass(myParentClass)) {
            myInitialisersPlaceModel.add(BaseExpressionToFieldHandler.InitializationPlace.IN_SETUP_METHOD);
        }
        initializeInitializerPlace(myInitializerExpression, IntroduceFieldDialog.ourLastInitializerPlace);
        if (myInitialisersPlaceModel.getSize() > 1) {
            Label initLabel = Label.create(LocalizeValue.join(RefactoringLocalize.initializeInBorderTitle(), LocalizeValue.colon()));
            groupPanel.add(initLabel);
            ComboBox<BaseExpressionToFieldHandler.InitializationPlace> initializersCombo = ComboBox.create(myInitialisersPlaceModel);
            KeyboardComboSwitcher.setupActions(initializersCombo, myParentClass.getProject());
            initLabel.setTarget(initializersCombo);
            initializersCombo.setTextRenderer(IntroduceFieldPopupPanel::getPresentableText);
            initializersCombo.selectFirst();
            initializersCombo.addValueListener(event -> {
                itemListener.run();
                finalUpdater.run();
            });
            groupPanel.add(initializersCombo);
            myInitializerCombo = initializersCombo;
        }
        return groupPanel;
    }

    public static LocalizeValue getPresentableText(BaseExpressionToFieldHandler.@Nullable InitializationPlace value) {
        if (value == BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD) {
            return JavaLocalize.introduceFieldInitializationPlaceCurrentMethodShort();
        }
        else if (value == BaseExpressionToFieldHandler.InitializationPlace.IN_CONSTRUCTOR) {
            return JavaLocalize.introduceFieldInitializationPlaceConstructorShort();
        }
        else if (value == BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION) {
            return JavaLocalize.introduceFieldInitializationPlaceFieldDeclarationShort();
        }
        else if (value == BaseExpressionToFieldHandler.InitializationPlace.IN_SETUP_METHOD) {
            return JavaLocalize.introduceFieldInitializationPlaceSetupMethodShort();
        }
        return LocalizeValue.empty();
    }

    @Override
    @RequiredUIAccess
    protected boolean updateInitializationPlaceModel(boolean initializedInSetup) {
        removeInitializerPlace(BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION);
        removeInitializerPlace(BaseExpressionToFieldHandler.InitializationPlace.IN_CONSTRUCTOR);
        if (!initializedInSetup) {
            removeInitializerPlace(BaseExpressionToFieldHandler.InitializationPlace.IN_SETUP_METHOD);
        }
        else {
            return true;
        }
        return false;
    }

    @Override
    protected boolean hasSetUpChoice() {
        return myInitialisersPlaceModel.indexOf(BaseExpressionToFieldHandler.InitializationPlace.IN_SETUP_METHOD) > -1;
    }

    @Override
    @RequiredUIAccess
    public void setInitializeInFieldDeclaration() {
        ComboBox<BaseExpressionToFieldHandler.InitializationPlace> initializerCombo = myInitializerCombo;
        LOG.assertTrue(initializerCombo != null);
        if (initializerCombo != null) {
            initializerCombo.setValue(BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION);
        }
    }

    @Override
    @RequiredUIAccess
    protected void updateCbFinal() {
    }

    @Override
    protected boolean allowFinal() {
        BaseExpressionToFieldHandler.InitializationPlace selectedItem = getInitializerPlace();
        boolean allowFinal = selectedItem == BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION
            || (selectedItem == BaseExpressionToFieldHandler.InitializationPlace.IN_CONSTRUCTOR && !myWillBeDeclaredStatic);
        if (selectedItem == BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD && myIsCurrentMethodConstructor) {
            PsiMethod[] constructors = myParentClass.getConstructors();
            allowFinal = constructors.length <= 1;
        }
        return super.allowFinal() && allowFinal;
    }

    @Override
    @RequiredUIAccess
    protected void updateInitializerSelection() {
        if (myAllowInitInMethodIfAll || !isReplaceAllOccurrences()) {
            if (myInitialisersPlaceModel.indexOf(BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD) == -1) {
                myInitialisersPlaceModel.add(BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD, 0);
            }
        }
        else {
            removeInitializerPlace(BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD);
        }
    }

    @Override
    protected boolean shouldUpdateTypeSelector() {
        return false;
    }

    @Override
    @RequiredUIAccess
    protected Component appendCheckboxes(Runnable itemListener) {
        VerticalLayout panel = VerticalLayout.create();
        appendOccurrences(itemListener, panel);
        return panel;
    }

    @Override
    @RequiredUIAccess
    protected Component composeWholePanel(Component initializerPlacePanel, Component checkboxPanel) {
        VerticalLayout panel = VerticalLayout.create();
        // with one place to initialize in there is nothing to choose, and the empty row would only be a gap
        if (myInitializerCombo != null) {
            panel.add(initializerPlacePanel);
        }
        panel.add(checkboxPanel);
        return panel;
    }
}
