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

import com.intellij.java.impl.codeInsight.completion.JavaCompletionUtil;
import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.impl.refactoring.introduceParameter.AbstractJavaInplaceIntroducer;
import com.intellij.java.impl.refactoring.ui.JavaVisibilityPanel;
import com.intellij.java.impl.refactoring.ui.NameSuggestionsGenerator;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManagerImpl;
import com.intellij.java.impl.refactoring.ui.UnifiedNameSuggestionsManager;
import com.intellij.java.impl.refactoring.util.RefactoringMessageUtil;
import com.intellij.java.language.codeInsight.TestFrameworks;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.ApplicationPropertiesComponent;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.SuggestedNameInfo;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.MessageBoxes;
import consulo.ui.RadioButton;
import consulo.ui.RadioGroup;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.collection.ArrayUtil;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

class IntroduceFieldDialog extends RefactoringDialogDescriptor {
    private static final String INTRODUCE_FIELD_FINAL_CHECKBOX = "introduce.final.checkbox";

    public static BaseExpressionToFieldHandler.InitializationPlace ourLastInitializerPlace;

    private final PsiClass myParentClass;
    private final @Nullable PsiExpression myInitializerExpression;
    private final @Nullable String myEnteredName;
    private final @Nullable PsiLocalVariable myLocalVariable;
    private final boolean myIsCurrentMethodConstructor;
    private final boolean myIsInvokedOnDeclaration;
    private final boolean myWillBeDeclaredStatic;
    private final int myOccurrencesCount;
    private final boolean myHasWriteAccess;
    private final boolean myAllowInitInMethod;
    private final boolean myAllowInitInMethodIfAll;
    private final TypeSelectorManagerImpl myTypeSelectorManager;
    private boolean myReplaceAllOccurrences;

    private @Nullable UnifiedNameSuggestionsManager myNameSuggestionsManager;
    private @Nullable RadioGroup<BaseExpressionToFieldHandler.InitializationPlace> myInitializerPlaceGroup;
    private @Nullable RadioButton myRbInCurrentMethod;
    private @Nullable RadioButton myRbInFieldDeclaration;
    private @Nullable RadioButton myRbInConstructor;
    private @Nullable RadioButton myRbInSetUp;
    private @Nullable JavaVisibilityPanel myVisibilityPanel;
    private @Nullable CheckBox myCbReplaceAll;
    private @Nullable CheckBox myCbDeleteVariable;
    private boolean myCbDeleteVariableState;
    private @Nullable CheckBox myCbFinal;
    private boolean myCbFinalState;
    private boolean myOK;

    public IntroduceFieldDialog(
        Project project,
        PsiClass parentClass,
        @Nullable PsiExpression initializerExpression,
        @Nullable PsiLocalVariable localVariable,
        boolean isCurrentMethodConstructor,
        boolean isInvokedOnDeclaration,
        boolean willBeDeclaredStatic,
        PsiExpression[] occurrences,
        boolean allowInitInMethod,
        boolean allowInitInMethodIfAll,
        TypeSelectorManagerImpl typeSelectorManager,
        @Nullable String enteredName
    ) {
        super(project, RefactoringLocalize.introduceFieldTitle());
        myParentClass = parentClass;
        myInitializerExpression = initializerExpression;
        myEnteredName = enteredName;
        myLocalVariable = localVariable;
        myIsCurrentMethodConstructor = isCurrentMethodConstructor;
        myIsInvokedOnDeclaration = isInvokedOnDeclaration;
        myWillBeDeclaredStatic = willBeDeclaredStatic;
        myOccurrencesCount = occurrences.length;
        boolean hasWriteAccess = false;
        for (PsiExpression occurrence : occurrences) {
            if (PsiUtil.isAccessedForWriting(occurrence)) {
                hasWriteAccess = true;
                break;
            }
        }
        myHasWriteAccess = hasWriteAccess;
        myAllowInitInMethod = allowInitInMethod;
        myAllowInitInMethodIfAll = allowInitInMethodIfAll;
        myTypeSelectorManager = typeSelectorManager;
    }

    /**
     * @return whether the user pressed OK
     */
    @RequiredUIAccess
    public CompletableFuture<Boolean> showAndGetAsync() {
        return showAsync().handle((value, error) -> error == null && value != null && myOK);
    }

    public void setReplaceAllOccurrences(boolean replaceAll) {
        myReplaceAllOccurrences = replaceAll;
        CheckBox replaceAllCb = myCbReplaceAll;
        if (replaceAllCb != null) {
            replaceAllCb.setValue(replaceAll);
        }
    }

    @Override
    protected boolean hasPreviewButton() {
        return false;
    }

    @Override
    public String getHelpId() {
        return HelpID.INTRODUCE_FIELD;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#com.intellij.refactoring.introduceField.IntroduceFieldDialog";
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        return manager == null ? null : manager.getNameField();
    }

    public String getEnteredName() {
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        return manager == null ? "" : manager.getEnteredName();
    }

    public BaseExpressionToFieldHandler.InitializationPlace getInitializerPlace() {
        RadioGroup<BaseExpressionToFieldHandler.InitializationPlace> group = myInitializerPlaceGroup;
        BaseExpressionToFieldHandler.InitializationPlace place = group == null ? null : group.getValue();
        return place == null ? BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION : place;
    }

    @PsiModifier.ModifierConstant
    public String getFieldVisibility() {
        JavaVisibilityPanel visibilityPanel = myVisibilityPanel;
        String visibility = visibilityPanel == null ? null : visibilityPanel.getVisibility();
        return visibility == null ? PsiModifier.PRIVATE : visibility;
    }

    public boolean isReplaceAllOccurrences() {
        if (myIsInvokedOnDeclaration) {
            return true;
        }
        if (myOccurrencesCount <= 1) {
            return false;
        }
        CheckBox replaceAll = myCbReplaceAll;
        return replaceAll != null && replaceAll.getValueOrError();
    }

    public boolean isDeleteVariable() {
        if (myIsInvokedOnDeclaration) {
            return true;
        }
        CheckBox deleteVariable = myCbDeleteVariable;
        return deleteVariable != null && deleteVariable.getValueOrError();
    }

    public boolean isDeclareFinal() {
        CheckBox cbFinal = myCbFinal;
        return cbFinal != null && cbFinal.getValueOrError();
    }

    public @Nullable PsiType getFieldType() {
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        return manager == null ? myTypeSelectorManager.getDefaultType() : manager.getSelectedType();
    }

    @Override
    @RequiredUIAccess
    @RequiredReadAction
    protected Component createContentComponent(Disposable uiDisposable) {
        UnifiedNameSuggestionsManager manager = new UnifiedNameSuggestionsManager(
            myProject,
            myTypeSelectorManager,
            createGenerator(
                myWillBeDeclaredStatic,
                myLocalVariable,
                myInitializerExpression,
                myIsInvokedOnDeclaration,
                myEnteredName,
                myParentClass,
                myProject
            )
        );
        myNameSuggestionsManager = manager;
        manager.getNameField().addValueListener(event -> validateButtons());

        RadioGroup<BaseExpressionToFieldHandler.InitializationPlace> group = RadioGroup.create();
        myInitializerPlaceGroup = group;
        RadioButton inCurrentMethod =
            group.newButton(RefactoringLocalize.currentMethodRadio(), BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD);
        inCurrentMethod.setEnabled(myAllowInitInMethod);
        myRbInCurrentMethod = inCurrentMethod;
        RadioButton inFieldDeclaration = group.newButton(
            RefactoringLocalize.fieldDeclarationRadio(),
            BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION
        );
        myRbInFieldDeclaration = inFieldDeclaration;
        RadioButton inConstructor =
            group.newButton(RefactoringLocalize.classConstructorsRadio(), BaseExpressionToFieldHandler.InitializationPlace.IN_CONSTRUCTOR);
        myRbInConstructor = inConstructor;
        VerticalLayout initializationPanel = VerticalLayout.create();
        initializationPanel.add(inCurrentMethod);
        initializationPanel.add(inFieldDeclaration);
        initializationPanel.add(inConstructor);
        if (TestFrameworks.getInstance().isTestClass(myParentClass)) {
            RadioButton inSetUp =
                group.newButton(RefactoringLocalize.setupMethodRadio(), BaseExpressionToFieldHandler.InitializationPlace.IN_SETUP_METHOD);
            myRbInSetUp = inSetUp;
            initializationPanel.add(inSetUp);
        }

        JavaVisibilityPanel visibilityPanel = new JavaVisibilityPanel(false, false);
        myVisibilityPanel = visibilityPanel;

        HorizontalLayout groupPanel = HorizontalLayout.create(Space.LARGE);
        groupPanel.add(LabeledLayout.create(RefactoringLocalize.initializeInBorderTitle(), initializationPanel));
        groupPanel.add(visibilityPanel.getComponent());

        VerticalLayout checkboxes = VerticalLayout.create();
        CheckBox cbFinal = CheckBox.create(RefactoringLocalize.declareFinal());
        myCbFinal = cbFinal;
        checkboxes.add(cbFinal);
        if (myOccurrencesCount > 1) {
            CheckBox replaceAll = CheckBox.create(RefactoringLocalize.replaceAllOccurrencesOfExpression0Occurrences(myOccurrencesCount));
            replaceAll.setValue(myReplaceAllOccurrences);
            myCbReplaceAll = replaceAll;
            checkboxes.add(replaceAll);
            if (myIsInvokedOnDeclaration) {
                replaceAll.setEnabled(false);
                replaceAll.setValue(true);
            }
        }
        if (myLocalVariable != null) {
            CheckBox deleteVariable = CheckBox.create(RefactoringLocalize.deleteVariableDeclaration());
            if (myCbReplaceAll != null) {
                deleteVariable.paddingBuilder().leftSet(Space.LARGE).apply();
            }
            myCbDeleteVariable = deleteVariable;
            checkboxes.add(deleteVariable);
            if (myIsInvokedOnDeclaration) {
                deleteVariable.setEnabled(false);
                deleteVariable.setValue(true);
            }
            else {
                deleteVariable.addValueListener(event -> {
                    if (deleteVariable.isEnabled()) {
                        myCbDeleteVariableState = deleteVariable.getValueOrError();
                    }
                });
            }
        }

        initializeInitializerPlace();
        String lastVisibility = JavaRefactoringSettings.getInstance().INTRODUCE_FIELD_VISIBILITY;
        visibilityPanel.setVisibility(lastVisibility != null ? lastVisibility : PsiModifier.PRIVATE);
        myCbFinalState = ApplicationPropertiesComponent.getInstance().getBoolean(INTRODUCE_FIELD_FINAL_CHECKBOX, true);

        cbFinal.addValueListener(event -> {
            if (cbFinal.isEnabled()) {
                myCbFinalState = cbFinal.getValueOrError();
            }
        });
        group.addValueListener(event -> {
            occurrencesChanged();
            updateCbFinal();
        });
        CheckBox replaceAll = myCbReplaceAll;
        if (replaceAll != null) {
            replaceAll.addValueListener(event -> {
                occurrencesChanged();
                updateCbFinal();
                updateCbDeleteVariable();
            });
        }
        occurrencesChanged();
        updateCbDeleteVariable();
        updateCbFinal();

        VerticalLayout layout = VerticalLayout.create();
        layout.add(FormBuilder.create()
            .addLabeled(
                myWillBeDeclaredStatic ? RefactoringLocalize.introduceFieldStaticFieldOfType() : RefactoringLocalize.introduceFieldFieldOfType(),
                manager.getTypeField()
            )
            .addLabeled(RefactoringLocalize.namePrompt(), manager.getNameField())
            .build());
        layout.add(groupPanel);
        layout.add(checkboxes);
        return layout;
    }

    @RequiredReadAction
    private void initializeInitializerPlace() {
        RadioButton inCurrentMethod = myRbInCurrentMethod;
        RadioButton inFieldDeclaration = myRbInFieldDeclaration;
        RadioButton inConstructor = myRbInConstructor;
        RadioButton inSetUp = myRbInSetUp;
        if (inCurrentMethod == null || inFieldDeclaration == null || inConstructor == null) {
            return;
        }
        PsiExpression initializerExpression = myInitializerExpression;
        if (initializerExpression != null) {
            IntroduceFieldCentralPanel.setEnabledInitializationPlaces(
                initializerExpression,
                initializerExpression,
                inSetUp != null,
                this::updateInitializationPlaceModel
            );
            if (!myAllowInitInMethod) {
                inCurrentMethod.setEnabled(false);
            }
        }
        else {
            inConstructor.setEnabled(false);
            inCurrentMethod.setEnabled(false);
            inFieldDeclaration.setEnabled(false);
            if (inSetUp != null) {
                inSetUp.setEnabled(false);
            }
        }

        BaseExpressionToFieldHandler.InitializationPlace lastPlace = ourLastInitializerPlace;
        PsiMethod setUpMethod = TestFrameworks.getInstance().findSetUpMethod(myParentClass);
        if (inSetUp != null && inSetUp.isEnabled() && (
            initializerExpression != null && PsiTreeUtil.isAncestor(setUpMethod, initializerExpression, false)
                || lastPlace == BaseExpressionToFieldHandler.InitializationPlace.IN_SETUP_METHOD
                && TestFrameworks.getInstance().isTestClass(myParentClass)
        )) {
            select(BaseExpressionToFieldHandler.InitializationPlace.IN_SETUP_METHOD);
        }
        else if (lastPlace == BaseExpressionToFieldHandler.InitializationPlace.IN_CONSTRUCTOR && inConstructor.isEnabled()) {
            select(BaseExpressionToFieldHandler.InitializationPlace.IN_CONSTRUCTOR);
        }
        else if (lastPlace == BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION && inFieldDeclaration.isEnabled()) {
            select(BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION);
        }
        else {
            selectInCurrentMethod();
        }
    }

    private boolean updateInitializationPlaceModel(boolean initializedInSetup) {
        RadioButton inFieldDeclaration = myRbInFieldDeclaration;
        RadioButton inConstructor = myRbInConstructor;
        if (inFieldDeclaration != null) {
            inFieldDeclaration.setEnabled(false);
        }
        if (inConstructor != null) {
            inConstructor.setEnabled(false);
        }
        CheckBox cbFinal = myCbFinal;
        if (cbFinal != null) {
            cbFinal.setEnabled(false);
        }
        RadioButton inSetUp = myRbInSetUp;
        if (inSetUp != null) {
            if (!initializedInSetup) {
                inSetUp.setEnabled(false);
            }
            else {
                return true;
            }
        }
        return false;
    }

    private void select(BaseExpressionToFieldHandler.InitializationPlace place) {
        RadioGroup<BaseExpressionToFieldHandler.InitializationPlace> group = myInitializerPlaceGroup;
        if (group != null) {
            group.setValue(place);
        }
    }

    private void selectInCurrentMethod() {
        RadioButton inCurrentMethod = myRbInCurrentMethod;
        RadioButton inFieldDeclaration = myRbInFieldDeclaration;
        if (inCurrentMethod != null && inCurrentMethod.isEnabled()) {
            select(BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD);
        }
        else if (inFieldDeclaration != null && inFieldDeclaration.isEnabled()) {
            select(BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION);
        }
        else {
            select(BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD);
        }
    }

    @RequiredUIAccess
    private void occurrencesChanged() {
        RadioButton inCurrentMethod = myRbInCurrentMethod;
        if (myCbReplaceAll != null && myAllowInitInMethod && inCurrentMethod != null) {
            inCurrentMethod.setEnabled(myAllowInitInMethodIfAll || !isReplaceAllOccurrences());
            if (!inCurrentMethod.isEnabled() && getInitializerPlace() == BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD) {
                select(BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION);
            }
        }
        myTypeSelectorManager.setAllOccurrences(isReplaceAllOccurrencesChecked());
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        if (manager != null) {
            manager.updateTypes();
        }
    }

    private boolean isReplaceAllOccurrencesChecked() {
        CheckBox replaceAll = myCbReplaceAll;
        return replaceAll != null && replaceAll.getValueOrError();
    }

    @RequiredUIAccess
    private void updateCbDeleteVariable() {
        CheckBox deleteVariable = myCbDeleteVariable;
        if (deleteVariable == null || myIsInvokedOnDeclaration || myCbReplaceAll == null) {
            return;
        }
        if (!isReplaceAllOccurrencesChecked()) {
            deleteVariable.setEnabled(false);
            deleteVariable.setValue(false, false);
        }
        else {
            deleteVariable.setEnabled(true);
            deleteVariable.setValue(myCbDeleteVariableState, false);
        }
    }

    @RequiredUIAccess
    private void updateCbFinal() {
        CheckBox cbFinal = myCbFinal;
        if (cbFinal == null) {
            return;
        }
        if (!allowFinal()) {
            cbFinal.setEnabled(false);
            cbFinal.setValue(false, false);
        }
        else {
            cbFinal.setEnabled(true);
            cbFinal.setValue(myCbFinalState, false);
        }
    }

    private boolean allowFinal() {
        BaseExpressionToFieldHandler.InitializationPlace place = getInitializerPlace();
        boolean allowFinal = place == BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION
            || place == BaseExpressionToFieldHandler.InitializationPlace.IN_CONSTRUCTOR && !myWillBeDeclaredStatic;
        if (place == BaseExpressionToFieldHandler.InitializationPlace.IN_CURRENT_METHOD && myIsCurrentMethodConstructor) {
            allowFinal = myParentClass.getConstructors().length <= 1;
        }
        return !(myHasWriteAccess && isReplaceAllOccurrences()) && allowFinal;
    }

    @Override
    protected void canRun() throws ConfigurationException {
        String fieldName = getEnteredName();
        if ("".equals(fieldName)) {
            throw new ConfigurationException(RefactoringLocalize.noFieldNameSpecified());
        }
        if (!PsiNameHelper.getInstance(myProject).isIdentifier(fieldName)) {
            throw new ConfigurationException(LocalizeValue.ofNullable(RefactoringMessageUtil.getIncorrectIdentifierMessage(fieldName)));
        }
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        String fieldName = getEnteredName();
        PsiField oldField = myParentClass.findFieldByName(fieldName, true);
        if (oldField == null) {
            finishOK();
            return;
        }
        PsiClass containingClass = oldField.getContainingClass();
        UIAccess uiAccess = UIAccess.current();
        MessageBoxes.yesNo()
            .asWarning()
            .title(IntroduceFieldHandler.REFACTORING_NAME)
            .text(RefactoringLocalize.fieldExists(fieldName, containingClass == null ? "" : containingClass.getQualifiedName()))
            .showAsync(myProject)
            .whenCompleteAsync((yes, error) -> {
                if (Boolean.TRUE.equals(yes)) {
                    finishOK();
                }
            }, uiAccess);
    }

    @RequiredUIAccess
    private void finishOK() {
        CheckBox cbFinal = myCbFinal;
        if (cbFinal != null && cbFinal.isEnabled()) {
            ApplicationPropertiesComponent.getInstance().setValue(INTRODUCE_FIELD_FINAL_CHECKBOX, String.valueOf(myCbFinalState));
        }
        ourLastInitializerPlace = getInitializerPlace();
        JavaRefactoringSettings.getInstance().INTRODUCE_FIELD_VISIBILITY = getFieldVisibility();

        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        if (manager != null) {
            manager.nameSelected();
        }
        myOK = true;
        closeOKAction();
    }

    static NameSuggestionsGenerator createGenerator(
        final boolean willBeDeclaredStatic,
        final PsiLocalVariable localVariable,
        final PsiExpression initializerExpression,
        final boolean isInvokedOnDeclaration,
        @Nullable final String enteredName,
        final PsiClass parentClass,
        final Project project
    ) {
        return new NameSuggestionsGenerator() {
            private final JavaCodeStyleManager myCodeStyleManager = JavaCodeStyleManager.getInstance(project);

            @RequiredReadAction
            public SuggestedNameInfo getSuggestedNameInfo(PsiType type) {
                VariableKind variableKind = willBeDeclaredStatic ? VariableKind.STATIC_FIELD : VariableKind.FIELD;

                String propertyName = null;
                if (isInvokedOnDeclaration) {
                    propertyName = myCodeStyleManager.variableNameToPropertyName(localVariable.getName(), VariableKind.LOCAL_VARIABLE);
                }
                SuggestedNameInfo nameInfo =
                    myCodeStyleManager.suggestVariableName(variableKind, propertyName, initializerExpression, type);
                if (initializerExpression != null) {
                    String[] names = nameInfo.names;
                    for (int i = 0, namesLength = names.length; i < namesLength; i++) {
                        String name = names[i];
                        if (parentClass.findFieldByName(name, false) != null) {
                            names[i] = myCodeStyleManager.suggestUniqueVariableName(name, initializerExpression, true);
                        }
                    }
                }
                String[] strings =
                    AbstractJavaInplaceIntroducer.appendUnresolvedExprName(JavaCompletionUtil.completeVariableNameForRefactoring(
                        myCodeStyleManager,
                        type,
                        VariableKind.LOCAL_VARIABLE,
                        nameInfo
                    ), initializerExpression);
                return new SuggestedNameInfo.Delegate(enteredName != null ? ArrayUtil.mergeArrays(
                    new String[]{enteredName},
                    strings
                ) : strings, nameInfo);
            }
        };
    }


}
