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
package com.intellij.java.impl.refactoring.introduceVariable;

import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManagerImpl;
import com.intellij.java.impl.refactoring.ui.UnifiedNameSuggestionsManager;
import com.intellij.java.impl.refactoring.util.RefactoringMessageUtil;
import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiNameHelper;
import com.intellij.java.language.psi.PsiType;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.language.codeStyle.CodeStyle;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.ui.EditorComboBox;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

class IntroduceVariableDialog extends RefactoringDialogDescriptor implements IntroduceVariableSettings {
    private final PsiExpression myExpression;
    private final int myOccurrencesCount;
    private final boolean myAnyLValueOccurences;
    private final boolean myDeclareFinalIfAll;
    private final TypeSelectorManagerImpl myTypeSelectorManager;
    private final IntroduceVariableBase.Validator myValidator;

    private @Nullable UnifiedNameSuggestionsManager myNameSuggestionsManager;
    private @Nullable CheckBox myCbReplaceAll;
    private @Nullable CheckBox myCbReplaceWrite;
    private boolean myCbReplaceWriteState = true;
    private @Nullable CheckBox myCbFinal;
    private boolean myCbFinalState;
    private boolean myOK;
    private boolean myValidating;

    IntroduceVariableDialog(
        Project project,
        PsiExpression expression,
        int occurrencesCount,
        boolean anyLValueOccurences,
        boolean declareFinalIfAll,
        TypeSelectorManagerImpl typeSelectorManager,
        IntroduceVariableBase.Validator validator
    ) {
        super(project, RefactoringLocalize.introduceVariableTitle());
        myExpression = expression;
        myOccurrencesCount = occurrencesCount;
        myAnyLValueOccurences = anyLValueOccurences;
        myDeclareFinalIfAll = declareFinalIfAll;
        myTypeSelectorManager = typeSelectorManager;
        myValidator = validator;
    }

    /**
     * @return the dialog as the settings once OK was pressed, {@code null} when cancelled
     */
    @RequiredUIAccess
    CompletableFuture<@Nullable IntroduceVariableSettings> showAndGetAsync() {
        return showAsync().handle((value, error) -> error == null && value != null && myOK ? this : null);
    }

    @Override
    protected boolean hasPreviewButton() {
        return false;
    }

    @Override
    public String getHelpId() {
        return HelpID.INTRODUCE_VARIABLE;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#com.intellij.refactoring.introduceVariable.IntroduceVariableDialog";
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        return manager == null ? null : manager.getNameField();
    }

    @Override
    public String getEnteredName() {
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        return manager == null ? "" : manager.getEnteredName();
    }

    @Override
    public boolean isReplaceAllOccurrences() {
        CheckBox replaceAll = myCbReplaceAll;
        return myOccurrencesCount > 1 && replaceAll != null && replaceAll.getValueOrError();
    }

    @Override
    public boolean isDeclareFinal() {
        CheckBox cbFinal = myCbFinal;
        return cbFinal != null && cbFinal.isEnabled() && myCbFinalState;
    }

    @Override
    public boolean isReplaceLValues() {
        CheckBox replaceWrite = myCbReplaceWrite;
        if (myOccurrencesCount <= 1 || !myAnyLValueOccurences || replaceWrite == null) {
            return true;
        }
        return replaceWrite.getValueOrError();
    }

    @Override
    public PsiType getSelectedType() {
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        PsiType type = manager == null ? null : manager.getSelectedType();
        return type == null ? myTypeSelectorManager.getDefaultType() : type;
    }

    @Override
    public boolean isOK() {
        return myOK;
    }

    @Override
    @RequiredUIAccess
    protected Component createContentComponent(Disposable uiDisposable) {
        UnifiedNameSuggestionsManager manager =
            new UnifiedNameSuggestionsManager(myProject, myTypeSelectorManager, type -> IntroduceVariableBase.getSuggestedName(type, myExpression));
        myNameSuggestionsManager = manager;
        EditorComboBox nameField = manager.getNameField();
        nameField.addValueListener(event -> validateButtons());

        VerticalLayout options = VerticalLayout.create();
        if (myOccurrencesCount > 1) {
            CheckBox replaceAll = CheckBox.create(RefactoringLocalize.replaceAllOccurences(myOccurrencesCount));
            myCbReplaceAll = replaceAll;
            options.add(replaceAll);
            replaceAll.addValueListener(event -> updateControls());

            if (myAnyLValueOccurences) {
                CheckBox replaceWrite = CheckBox.create(RefactoringLocalize.replaceWriteAccessOccurrences(), true);
                replaceWrite.paddingBuilder().leftSet(Space.LARGE).apply();
                myCbReplaceWrite = replaceWrite;
                options.add(replaceWrite);
                replaceWrite.addValueListener(event -> {
                    if (replaceWrite.isEnabled()) {
                        myCbReplaceWriteState = replaceWrite.getValueOrError();
                    }
                    updateControls();
                });
            }
        }

        Boolean createFinals = JavaRefactoringSettings.getInstance().INTRODUCE_LOCAL_CREATE_FINALS;
        myCbFinalState = createFinals == null ? JavaCodeStyle.of(CodeStyle.getSettings(myProject)).get(JavaCodeStyle.GENERATE_FINAL_LOCALS) : createFinals;
        CheckBox cbFinal = CheckBox.create(RefactoringLocalize.declareFinal(), myCbFinalState);
        myCbFinal = cbFinal;
        options.add(cbFinal);
        cbFinal.addValueListener(event -> {
            if (cbFinal.isEnabled()) {
                myCbFinalState = cbFinal.getValueOrError();
            }
        });

        updateControls();

        VerticalLayout layout = VerticalLayout.create();
        layout.add(FormBuilder.create()
            .addLabeled(RefactoringLocalize.variableOfType(), manager.getTypeField())
            .addLabeled(RefactoringLocalize.namePrompt(), nameField)
            .build());
        layout.add(options);
        return layout;
    }

    @RequiredUIAccess
    private void updateControls() {
        CheckBox replaceAll = myCbReplaceAll;
        CheckBox replaceWrite = myCbReplaceWrite;
        boolean all = replaceAll != null && replaceAll.getValueOrError();
        if (replaceWrite != null) {
            replaceWrite.setEnabled(all);
            replaceWrite.setValue(all && myCbReplaceWriteState, false);
        }

        myTypeSelectorManager.setAllOccurrences(all);
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        if (manager != null) {
            manager.updateTypes();
        }

        CheckBox cbFinal = myCbFinal;
        if (cbFinal == null) {
            return;
        }
        if (myDeclareFinalIfAll && all) {
            cbFinal.setEnabled(false);
            cbFinal.setValue(true, false);
        }
        else if (replaceWrite != null && replaceWrite.isEnabled() && replaceWrite.getValueOrError()) {
            cbFinal.setEnabled(false);
            cbFinal.setValue(false, false);
        }
        else {
            cbFinal.setEnabled(true);
            cbFinal.setValue(myCbFinalState, false);
        }
    }

    @Override
    protected void canRun() throws ConfigurationException {
        String name = getEnteredName();
        if (!PsiNameHelper.getInstance(myProject).isIdentifier(name)) {
            throw new ConfigurationException(LocalizeValue.ofNullable(RefactoringMessageUtil.getIncorrectIdentifierMessage(name)));
        }
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        if (myValidating) {
            return;
        }
        myValidating = true;
        UIAccess uiAccess = UIAccess.current();
        myValidator.isOKAsync(this).whenCompleteAsync((ok, error) -> {
            myValidating = false;
            if (error != null || !Boolean.TRUE.equals(ok)) {
                return;
            }
            UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
            if (manager != null) {
                manager.nameSelected();
            }
            CheckBox cbFinal = myCbFinal;
            if (cbFinal != null && cbFinal.isEnabled()) {
                JavaRefactoringSettings.getInstance().INTRODUCE_LOCAL_CREATE_FINALS = myCbFinalState;
            }
            myOK = true;
            closeOKAction();
        }, uiAccess);
    }
}
