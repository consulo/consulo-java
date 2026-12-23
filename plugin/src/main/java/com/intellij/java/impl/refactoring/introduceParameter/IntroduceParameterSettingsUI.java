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
package com.intellij.java.impl.refactoring.introduceParameter;

import com.intellij.java.impl.refactoring.IntroduceParameterRefactoring;
import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManager;
import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiLocalVariable;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiParameter;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.RadioButton;
import consulo.ui.RadioGroup;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.StateRestoringCheckBoxWrapper;
import consulo.ui.layout.VerticalLayout;
import consulo.util.collection.primitive.ints.IntList;
import consulo.util.collection.primitive.ints.IntLists;
import org.jspecify.annotations.Nullable;

/**
 * User: anna
 * Date: 2/27/11
 */
public abstract class IntroduceParameterSettingsUI {
    protected final boolean myIsInvokedOnDeclaration;
    protected final boolean myHasInitializer;

    protected @Nullable StateRestoringCheckBoxWrapper myCbDeleteLocalVariable;
    protected @Nullable StateRestoringCheckBoxWrapper myCbUseInitializer;
    protected @Nullable RadioButton myReplaceFieldsWithGettersNoneRadio;
    protected @Nullable RadioButton myReplaceFieldsWithGettersInaccessibleRadio;
    protected @Nullable RadioButton myReplaceFieldsWithGettersAllRadio;
    protected final RadioGroup<Integer> myReplaceFieldsWithGettersButtonGroup = RadioGroup.create();
    protected final @Nullable PsiParameter[] myParametersToRemove;
    protected final boolean[] myParametersToRemoveChecked;
    protected final boolean myIsLocalVariable;

    protected @Nullable CheckBox myCbReplaceAllOccurences;
    protected @Nullable CheckBox myCbGenerateDelegate;

    @RequiredReadAction
    public IntroduceParameterSettingsUI(
        @Nullable PsiLocalVariable onLocalVariable,
        @Nullable PsiExpression onExpression,
        PsiMethod methodToReplaceIn,
        IntList parametersToRemove
    ) {
        myHasInitializer = onLocalVariable != null && onLocalVariable.getInitializer() != null;
        myIsInvokedOnDeclaration = onExpression == null;
        PsiParameter[] parameters = methodToReplaceIn.getParameterList().getParameters();
        myParametersToRemove = new PsiParameter[parameters.length];
        myParametersToRemoveChecked = new boolean[parameters.length];
        parametersToRemove.forEach(paramNum -> myParametersToRemove[paramNum] = parameters[paramNum]);
        myIsLocalVariable = onLocalVariable != null;
    }

    protected boolean isDeleteLocalVariable() {
        StateRestoringCheckBoxWrapper cbDeleteLocalVariable = myCbDeleteLocalVariable;
        return myIsInvokedOnDeclaration || cbDeleteLocalVariable != null && cbDeleteLocalVariable.getValue();
    }

    protected boolean isUseInitializer() {
        if (myIsInvokedOnDeclaration) {
            return myHasInitializer;
        }
        StateRestoringCheckBoxWrapper cbUseInitializer = myCbUseInitializer;
        return cbUseInitializer != null && cbUseInitializer.getValue();
    }

    protected int getReplaceFieldsWithGetters() {
        if (isSelected(myReplaceFieldsWithGettersAllRadio)) {
            return IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_ALL;
        }
        else if (isSelected(myReplaceFieldsWithGettersInaccessibleRadio)) {
            return IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_INACCESSIBLE;
        }
        else if (isSelected(myReplaceFieldsWithGettersNoneRadio)) {
            return IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_NONE;
        }

        return IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_INACCESSIBLE;
    }

    private static boolean isSelected(@Nullable RadioButton radioButton) {
        return radioButton != null && radioButton.getValueOrError();
    }

    public boolean isReplaceAllOccurences() {
        CheckBox cbReplaceAllOccurences = myCbReplaceAllOccurences;
        return myIsInvokedOnDeclaration || cbReplaceAllOccurences != null && cbReplaceAllOccurences.getValueOrError();
    }

    public boolean isGenerateDelegate() {
        CheckBox cbGenerateDelegate = myCbGenerateDelegate;
        return cbGenerateDelegate != null && cbGenerateDelegate.getValueOrError();
    }

    @RequiredUIAccess
    protected Component createReplaceFieldsWithGettersPanel() {
        VerticalLayout radioButtonPanel = VerticalLayout.create();

        radioButtonPanel.add(Label.create(RefactoringLocalize.replaceFieldsUsedInExpressionsWithTheirGetters()));

        RadioButton noneRadio = myReplaceFieldsWithGettersButtonGroup.newButton(
            RefactoringLocalize.doNotReplace(),
            IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_NONE
        );
        myReplaceFieldsWithGettersNoneRadio = noneRadio;

        RadioButton inaccessibleRadio = myReplaceFieldsWithGettersButtonGroup.newButton(
            RefactoringLocalize.replaceFieldsInaccessibleInUsageContext(),
            IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_INACCESSIBLE
        );
        myReplaceFieldsWithGettersInaccessibleRadio = inaccessibleRadio;

        RadioButton allRadio = myReplaceFieldsWithGettersButtonGroup.newButton(
            RefactoringLocalize.replaceAllFields(),
            IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_ALL
        );
        myReplaceFieldsWithGettersAllRadio = allRadio;

        radioButtonPanel.add(noneRadio);
        radioButtonPanel.add(inaccessibleRadio);
        radioButtonPanel.add(allRadio);

        int currentSetting = JavaRefactoringSettings.getInstance().INTRODUCE_PARAMETER_REPLACE_FIELDS_WITH_GETTERS;

        if (currentSetting == IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_ALL
            || currentSetting == IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_INACCESSIBLE
            || currentSetting == IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_NONE) {
            myReplaceFieldsWithGettersButtonGroup.setValue(currentSetting);
        }

        return radioButtonPanel;
    }

    protected void saveSettings(JavaRefactoringSettings settings) {
        StateRestoringCheckBoxWrapper cbDeleteLocalVariable = myCbDeleteLocalVariable;
        if (cbDeleteLocalVariable != null) {
            settings.INTRODUCE_PARAMETER_DELETE_LOCAL_VARIABLE = cbDeleteLocalVariable.isSelectedWhenSelectable();
        }

        StateRestoringCheckBoxWrapper cbUseInitializer = myCbUseInitializer;
        if (cbUseInitializer != null) {
            settings.INTRODUCE_PARAMETER_USE_INITIALIZER = cbUseInitializer.isSelectedWhenSelectable();
        }
    }

    protected IntList getParametersToRemove() {
        IntList parameters = IntLists.newArrayList();
        for (int i = 0; i < myParametersToRemoveChecked.length; i++) {
            if (myParametersToRemoveChecked[i]) {
                parameters.add(i);
            }
        }
        return parameters;
    }

    @RequiredUIAccess
    protected void updateControls(@Nullable CheckBox[] removeParamsCb) {
        CheckBox cbReplaceAllOccurences = myCbReplaceAllOccurences;
        if (cbReplaceAllOccurences != null) {
            boolean replaceAll = cbReplaceAllOccurences.getValueOrError();
            for (CheckBox box : removeParamsCb) {
                if (box != null) {
                    box.setEnabled(replaceAll);
                    box.setValue(replaceAll);
                }
            }
            StateRestoringCheckBoxWrapper cbDeleteLocalVariable = myCbDeleteLocalVariable;
            if (replaceAll) {
                if (cbDeleteLocalVariable != null) {
                    cbDeleteLocalVariable.makeSelectable();
                }
            }
            else {
                if (cbDeleteLocalVariable != null) {
                    cbDeleteLocalVariable.makeUnselectable(false);
                }
            }
        }
    }

    protected void updateTypeSelector() {
        CheckBox cbReplaceAllOccurences = myCbReplaceAllOccurences;
        if (cbReplaceAllOccurences != null) {
            getTypeSelectionManager().setAllOccurrences(cbReplaceAllOccurences.getValueOrError());
        }
        else {
            getTypeSelectionManager().setAllOccurrences(myIsInvokedOnDeclaration);
        }
    }

    protected abstract TypeSelectorManager getTypeSelectionManager();

    @RequiredUIAccess
    @RequiredReadAction
    protected void createRemoveParamsPanel(VerticalLayout panel) {
        @Nullable CheckBox[] removeParamsCb = new CheckBox[myParametersToRemove.length];
        for (int i = 0; i < myParametersToRemove.length; i++) {
            PsiParameter parameter = myParametersToRemove[i];
            if (parameter == null) {
                continue;
            }
            CheckBox cb = CheckBox.create(RefactoringLocalize.removeParameter0NoLongerUsed(parameter.getName()), true);
            cb.setFocusable(false);
            removeParamsCb[i] = cb;
            panel.add(cb);
            int i1 = i;
            cb.addValueListener(event -> myParametersToRemoveChecked[i1] = cb.getValueOrError());
            myParametersToRemoveChecked[i] = true;
        }

        updateControls(removeParamsCb);
        CheckBox cbReplaceAllOccurences = myCbReplaceAllOccurences;
        if (cbReplaceAllOccurences != null) {
            cbReplaceAllOccurences.addValueListener(event -> updateControls(removeParamsCb));
        }
    }

    @RequiredReadAction
    public boolean isParamToRemove(PsiParameter param) {
        CheckBox cbReplaceAllOccurences = myCbReplaceAllOccurences;
        if (cbReplaceAllOccurences != null && !cbReplaceAllOccurences.getValueOrError()) {
            return false;
        }
        if (param.isVarArgs()) {
            return myParametersToRemove[myParametersToRemove.length - 1] != null;
        }
        int parameterIndex = ((PsiMethod) param.getDeclarationScope()).getParameterList().getParameterIndex(param);
        return myParametersToRemove[parameterIndex] != null;
    }

    @RequiredUIAccess
    protected void createLocalVariablePanel(VerticalLayout panel, JavaRefactoringSettings settings) {
        if (myIsLocalVariable && !myIsInvokedOnDeclaration) {
            StateRestoringCheckBoxWrapper cbDeleteLocalVariable =
                new StateRestoringCheckBoxWrapper(RefactoringLocalize.deleteVariableDeclaration());
            myCbDeleteLocalVariable = cbDeleteLocalVariable;

            panel.add(cbDeleteLocalVariable.getComponent());
            cbDeleteLocalVariable.setValue(settings.INTRODUCE_PARAMETER_DELETE_LOCAL_VARIABLE);

            if (myHasInitializer) {
                StateRestoringCheckBoxWrapper cbUseInitializer =
                    new StateRestoringCheckBoxWrapper(RefactoringLocalize.useVariableInitializerToInitializeParameter());
                cbUseInitializer.setValue(settings.INTRODUCE_PARAMETER_USE_INITIALIZER);
                myCbUseInitializer = cbUseInitializer;

                panel.add(cbUseInitializer.getComponent());
            }
        }
    }

    @RequiredUIAccess
    protected void createDelegateCb(VerticalLayout panel) {
        CheckBox cbGenerateDelegate = CheckBox.create(RefactoringLocalize.delegationPanelDelegateViaOverloadingMethod());
        cbGenerateDelegate.setFocusable(false);
        myCbGenerateDelegate = cbGenerateDelegate;
        panel.add(cbGenerateDelegate);
    }

    @RequiredUIAccess
    protected void createOccurrencesCb(VerticalLayout panel, int occurenceNumber) {
        CheckBox cbReplaceAllOccurences = CheckBox.create(RefactoringLocalize.replaceAllOccurences(occurenceNumber));
        cbReplaceAllOccurences.setFocusable(false);
        myCbReplaceAllOccurences = cbReplaceAllOccurences;

        panel.add(cbReplaceAllOccurences);
        cbReplaceAllOccurences.setValue(false);
    }

    @RequiredUIAccess
    public void setReplaceAllOccurrences(boolean replaceAll) {
        CheckBox cbReplaceAllOccurences = myCbReplaceAllOccurences;
        if (cbReplaceAllOccurences != null) {
            cbReplaceAllOccurences.setValue(replaceAll);
        }
    }
}
