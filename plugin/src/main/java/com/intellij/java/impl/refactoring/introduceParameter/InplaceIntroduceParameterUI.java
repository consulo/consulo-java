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
package com.intellij.java.impl.refactoring.introduceParameter;

import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import com.intellij.java.impl.refactoring.IntroduceParameterRefactoring;
import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManager;
import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiLocalVariable;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiParameter;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.codeStyle.CodeStyle;
import consulo.language.editor.refactoring.introduce.inplace.KeyboardComboSwitcher;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.Presentation;
import consulo.ui.layout.VerticalLayout;
import consulo.util.collection.primitive.ints.IntList;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * User: anna
 */
public abstract class InplaceIntroduceParameterUI extends IntroduceParameterSettingsUI {
    private @Nullable ComboBox<Integer> myReplaceFieldsCb;
    private boolean myHasWriteAccess;
    private final Project myProject;
    private final TypeSelectorManager myTypeSelectorManager;

    @RequiredReadAction
    public InplaceIntroduceParameterUI(
        Project project,
        @Nullable PsiLocalVariable onLocalVariable,
        @Nullable PsiExpression onExpression,
        PsiMethod methodToReplaceIn,
        IntList parametersToRemove,
        TypeSelectorManager typeSelectorManager,
        PsiExpression[] occurrences
    ) {
        super(onLocalVariable, onExpression, methodToReplaceIn, parametersToRemove);
        myProject = project;
        myTypeSelectorManager = typeSelectorManager;

        for (PsiExpression occurrence : occurrences) {
            if (PsiUtil.isAccessedForWriting(occurrence)) {
                myHasWriteAccess = true;
                break;
            }
        }
    }

    protected abstract @Nullable PsiParameter getParameter();

    @Override
    @RequiredUIAccess
    protected Component createReplaceFieldsWithGettersPanel() {
        ComboBox<Integer> replaceFieldsCb = ComboBox.create(List.of(
            IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_ALL,
            IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_INACCESSIBLE,
            IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_NONE
        ));
        replaceFieldsCb.setTextRenderer(value -> {
            if (value == null) {
                return LocalizeValue.empty();
            }
            LocalizeValue message = switch (value) {
                case IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_NONE -> RefactoringLocalize.doNotReplace();
                case IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_INACCESSIBLE ->
                    RefactoringLocalize.replaceFieldsInaccessibleInUsageContext();
                default -> RefactoringLocalize.replaceAllFields();
            };
            return message.map(Presentation.NO_MNEMONIC);
        });
        replaceFieldsCb.setValue(JavaRefactoringSettings.getInstance().INTRODUCE_PARAMETER_REPLACE_FIELDS_WITH_GETTERS);
        KeyboardComboSwitcher.setupActions(replaceFieldsCb, myProject);
        myReplaceFieldsCb = replaceFieldsCb;

        Label label = Label.create(RefactoringLocalize.replaceFieldsUsedInExpressionsWithTheirGetters());
        label.setTarget(replaceFieldsCb);

        VerticalLayout component = VerticalLayout.create();
        component.add(label);
        component.add(replaceFieldsCb);
        return component;
    }

    @Override
    protected int getReplaceFieldsWithGetters() {
        ComboBox<Integer> replaceFieldsCb = myReplaceFieldsCb;
        Integer selected = replaceFieldsCb != null ? replaceFieldsCb.getValue() : null;
        return selected != null ? selected : IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_INACCESSIBLE;
    }

    @Override
    protected TypeSelectorManager getTypeSelectionManager() {
        return myTypeSelectorManager;
    }

    public boolean isGenerateFinal() {
        return hasFinalModifier();
    }

    public boolean hasFinalModifier() {
        if (myHasWriteAccess) {
            return false;
        }
        Boolean createFinals = JavaRefactoringSettings.getInstance().INTRODUCE_PARAMETER_CREATE_FINALS;
        return createFinals == null ? JavaCodeStyle.of(CodeStyle.getSettings(myProject)).get(JavaCodeStyle.GENERATE_FINAL_PARAMETERS) : createFinals;
    }
}
