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

import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.IntroduceParameterRefactoring;
import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.impl.refactoring.ui.NameSuggestionsGenerator;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManagerImpl;
import com.intellij.java.impl.refactoring.ui.UnifiedNameSuggestionsManager;
import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiLocalVariable;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiNameHelper;
import com.intellij.java.language.psi.PsiParameter;
import com.intellij.java.language.psi.PsiType;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.java.localize.JavaRefactoringLocalize;
import consulo.language.codeStyle.CodeStyle;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.RadioButton;
import consulo.ui.RadioGroup;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.usage.UsageInfo;
import consulo.util.collection.primitive.ints.IntList;
import consulo.util.collection.primitive.ints.IntLists;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class IntroduceParameterDialog extends RefactoringDialogDescriptor {
    private final List<UsageInfo> myClassMembersList;
    private final int myOccurrenceNumber;
    private final PsiMethod myMethodToSearchFor;
    private final PsiMethod myMethodToReplaceIn;
    private final boolean myMustBeFinal;
    private final @Nullable PsiExpression myExpression;
    private final @Nullable PsiLocalVariable myLocalVar;
    private final NameSuggestionsGenerator myNameSuggestionsGenerator;
    private final TypeSelectorManagerImpl myTypeSelectorManager;
    private final boolean myIsInvokedOnDeclaration;
    private final boolean myHasInitializer;
    private final PsiParameter[] myParametersToRemove;
    private final boolean[] myParametersToRemoveChecked;
    private final CheckBox[] myRemoveParamsCb;
    private boolean myHasWriteAccess;
    private boolean myReplaceAllOccurrences;
    private boolean myGenerateDelegate;

    private @Nullable UnifiedNameSuggestionsManager myNameSuggestionsManager;
    private @Nullable CheckBox myCbReplaceAllOccurences;
    private @Nullable CheckBox myCbDeleteLocalVariable;
    private boolean myCbDeleteLocalVariableState;
    private @Nullable CheckBox myCbUseInitializer;
    private @Nullable CheckBox myCbDeclareFinal;
    private @Nullable CheckBox myCbGenerateDelegate;
    private @Nullable RadioGroup<Integer> myReplaceFieldsWithGettersGroup;

    IntroduceParameterDialog(
        Project project,
        List<UsageInfo> classMembersList,
        PsiExpression[] occurrences,
        @Nullable PsiLocalVariable onLocalVariable,
        @Nullable PsiExpression onExpression,
        NameSuggestionsGenerator generator,
        TypeSelectorManagerImpl typeSelectorManager,
        PsiMethod methodToSearchFor,
        PsiMethod methodToReplaceIn,
        IntList parametersToRemove,
        boolean mustBeFinal
    ) {
        super(project, RefactoringLocalize.introduceParameterTitle());
        myClassMembersList = classMembersList;
        myOccurrenceNumber = occurrences.length;
        for (PsiExpression occurrence : occurrences) {
            if (PsiUtil.isAccessedForWriting(occurrence)) {
                myHasWriteAccess = true;
                break;
            }
        }
        myExpression = onExpression;
        myLocalVar = onLocalVariable;
        myMethodToReplaceIn = methodToReplaceIn;
        myMustBeFinal = mustBeFinal;
        myMethodToSearchFor = methodToSearchFor;
        myNameSuggestionsGenerator = generator;
        myTypeSelectorManager = typeSelectorManager;

        myHasInitializer = onLocalVariable != null && onLocalVariable.getInitializer() != null;
        myIsInvokedOnDeclaration = onExpression == null;
        PsiParameter[] parameters = methodToReplaceIn.getParameterList().getParameters();
        myParametersToRemove = new PsiParameter[parameters.length];
        myParametersToRemoveChecked = new boolean[parameters.length];
        myRemoveParamsCb = new CheckBox[parameters.length];
        parametersToRemove.forEach(paramNum -> myParametersToRemove[paramNum] = parameters[paramNum]);
    }

    public void setReplaceAllOccurrences(boolean replaceAllOccurrences) {
        myReplaceAllOccurrences = replaceAllOccurrences;
    }

    public void setGenerateDelegate(boolean delegate) {
        myGenerateDelegate = delegate;
    }

    @Override
    public String getHelpId() {
        return HelpID.INTRODUCE_PARAMETER;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#com.intellij.refactoring.introduceParameter.IntroduceParameterDialog";
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        return manager == null ? null : manager.getNameField();
    }

    private String getParameterName() {
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        return manager == null ? "" : manager.getEnteredName().trim();
    }

    private @Nullable PsiType getSelectedType() {
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        return manager == null ? myTypeSelectorManager.getDefaultType() : manager.getSelectedType();
    }

    private boolean isDeclareFinal() {
        CheckBox declareFinal = myCbDeclareFinal;
        return declareFinal != null && declareFinal.getValueOrError();
    }

    private boolean isReplaceAllOccurences() {
        CheckBox replaceAll = myCbReplaceAllOccurences;
        return myIsInvokedOnDeclaration || replaceAll != null && replaceAll.getValueOrError();
    }

    private boolean isDeleteLocalVariable() {
        CheckBox deleteLocalVariable = myCbDeleteLocalVariable;
        return myIsInvokedOnDeclaration || deleteLocalVariable != null && deleteLocalVariable.getValueOrError();
    }

    private boolean isUseInitializer() {
        if (myIsInvokedOnDeclaration) {
            return myHasInitializer;
        }
        CheckBox useInitializer = myCbUseInitializer;
        return useInitializer != null && useInitializer.getValueOrError();
    }

    private boolean isGenerateDelegate() {
        CheckBox generateDelegate = myCbGenerateDelegate;
        return generateDelegate != null && generateDelegate.getValueOrError();
    }

    private int getReplaceFieldsWithGetters() {
        RadioGroup<Integer> group = myReplaceFieldsWithGettersGroup;
        Integer value = group == null ? null : group.getValue();
        return value == null ? IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_INACCESSIBLE : value;
    }

    private IntList getParametersToRemove() {
        IntList parameters = IntLists.newArrayList();
        for (int i = 0; i < myParametersToRemoveChecked.length; i++) {
            if (myParametersToRemoveChecked[i]) {
                parameters.add(i);
            }
        }
        return parameters;
    }

    @Override
    @RequiredUIAccess
    protected Component createContentComponent(Disposable uiDisposable) {
        UnifiedNameSuggestionsManager manager =
            new UnifiedNameSuggestionsManager(myProject, myTypeSelectorManager, myNameSuggestionsGenerator);
        myNameSuggestionsManager = manager;
        manager.getNameField().addValueListener(event -> validateButtons());

        JavaRefactoringSettings settings = JavaRefactoringSettings.getInstance();
        VerticalLayout options = VerticalLayout.create();

        if (myOccurrenceNumber > 1 && !myIsInvokedOnDeclaration) {
            CheckBox replaceAll = CheckBox.create(RefactoringLocalize.replaceAllOccurences(myOccurrenceNumber), myReplaceAllOccurrences);
            myCbReplaceAllOccurences = replaceAll;
            options.add(replaceAll);
        }

        if (myLocalVar != null && !myIsInvokedOnDeclaration) {
            CheckBox deleteLocalVariable =
                CheckBox.create(RefactoringLocalize.deleteVariableDeclaration(), settings.INTRODUCE_PARAMETER_DELETE_LOCAL_VARIABLE);
            myCbDeleteLocalVariableState = settings.INTRODUCE_PARAMETER_DELETE_LOCAL_VARIABLE;
            deleteLocalVariable.addValueListener(event -> {
                if (deleteLocalVariable.isEnabled()) {
                    myCbDeleteLocalVariableState = deleteLocalVariable.getValueOrError();
                }
            });
            indent(deleteLocalVariable);
            myCbDeleteLocalVariable = deleteLocalVariable;
            options.add(deleteLocalVariable);
            if (myHasInitializer) {
                CheckBox useInitializer = CheckBox.create(
                    RefactoringLocalize.useVariableInitializerToInitializeParameter(),
                    settings.INTRODUCE_PARAMETER_USE_INITIALIZER
                );
                myCbUseInitializer = useInitializer;
                options.add(useInitializer);
            }
        }

        for (int i = 0; i < myParametersToRemove.length; i++) {
            PsiParameter parameter = myParametersToRemove[i];
            if (parameter == null) {
                continue;
            }
            CheckBox cb = CheckBox.create(RefactoringLocalize.removeParameter0NoLongerUsed(parameter.getName()), true);
            int index = i;
            cb.addValueListener(event -> myParametersToRemoveChecked[index] = cb.getValueOrError());
            myRemoveParamsCb[i] = cb;
            myParametersToRemoveChecked[i] = true;
            indent(cb);
            options.add(cb);
        }

        Boolean settingsFinals = settings.INTRODUCE_PARAMETER_CREATE_FINALS;
        CheckBox declareFinal = CheckBox.create(
            RefactoringLocalize.declareFinal(),
            settingsFinals == null ? JavaCodeStyle.of(CodeStyle.getSettings(myProject)).get(JavaCodeStyle.GENERATE_FINAL_PARAMETERS) : settingsFinals
        );
        myCbDeclareFinal = declareFinal;
        options.add(declareFinal);

        CheckBox generateDelegate = CheckBox.create(RefactoringLocalize.delegationPanelDelegateViaOverloadingMethod(), myGenerateDelegate);
        myCbGenerateDelegate = generateDelegate;
        options.add(generateDelegate);

        updateControls();
        if (myMustBeFinal) {
            declareFinal.setValue(true);
            declareFinal.setEnabled(false);
        }
        else if (myHasWriteAccess && isReplaceAllOccurences()) {
            declareFinal.setValue(false);
            declareFinal.setEnabled(false);
        }
        CheckBox replaceAll = myCbReplaceAllOccurences;
        if (replaceAll != null) {
            replaceAll.addValueListener(event -> updateControls());
        }

        VerticalLayout layout = VerticalLayout.create();
        layout.add(FormBuilder.create()
            .addLabeled(RefactoringLocalize.parameterOfType(), manager.getTypeField())
            .addLabeled(RefactoringLocalize.namePrompt(), manager.getNameField())
            .build());
        layout.add(options);
        if (Util.anyFieldsWithGettersPresent(myClassMembersList)) {
            layout.add(createReplaceFieldsWithGettersPanel());
        }
        return layout;
    }

    @RequiredUIAccess
    private static void indent(Component component) {
        component.paddingBuilder().leftSet(Space.LARGE).apply();
    }

    @RequiredUIAccess
    private Component createReplaceFieldsWithGettersPanel() {
        RadioGroup<Integer> group = RadioGroup.create();
        myReplaceFieldsWithGettersGroup = group;
        RadioButton none = group.newButton(RefactoringLocalize.doNotReplace(), IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_NONE);
        RadioButton inaccessible = group.newButton(
            RefactoringLocalize.replaceFieldsInaccessibleInUsageContext(),
            IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_INACCESSIBLE
        );
        RadioButton all = group.newButton(RefactoringLocalize.replaceAllFields(), IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_ALL);

        int currentSetting = JavaRefactoringSettings.getInstance().INTRODUCE_PARAMETER_REPLACE_FIELDS_WITH_GETTERS;
        if (currentSetting == IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_ALL
            || currentSetting == IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_INACCESSIBLE
            || currentSetting == IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_NONE) {
            group.setValue(currentSetting);
        }

        VerticalLayout panel = VerticalLayout.create();
        panel.add(Label.create(RefactoringLocalize.replaceFieldsUsedInExpressionsWithTheirGetters()));
        panel.add(none);
        panel.add(inaccessible);
        panel.add(all);
        return panel;
    }

    @RequiredUIAccess
    private void updateControls() {
        CheckBox replaceAll = myCbReplaceAllOccurences;
        if (replaceAll != null) {
            boolean selected = replaceAll.getValueOrError();
            for (CheckBox box : myRemoveParamsCb) {
                if (box != null) {
                    box.setEnabled(selected);
                    box.setValue(selected);
                }
            }
            myTypeSelectorManager.setAllOccurrences(selected);
            CheckBox deleteLocalVariable = myCbDeleteLocalVariable;
            if (deleteLocalVariable != null) {
                deleteLocalVariable.setEnabled(selected);
                deleteLocalVariable.setValue(selected && myCbDeleteLocalVariableState, false);
            }
        }
        else {
            myTypeSelectorManager.setAllOccurrences(myIsInvokedOnDeclaration);
        }
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        if (manager != null) {
            manager.updateTypes();
        }
        updateFinalState();
    }

    @RequiredUIAccess
    private void updateFinalState() {
        CheckBox declareFinal = myCbDeclareFinal;
        if (myHasWriteAccess && declareFinal != null) {
            declareFinal.setEnabled(!isReplaceAllOccurences());
            if (isReplaceAllOccurences()) {
                declareFinal.setValue(false);
            }
        }
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        JavaRefactoringSettings settings = JavaRefactoringSettings.getInstance();
        settings.INTRODUCE_PARAMETER_REPLACE_FIELDS_WITH_GETTERS = getReplaceFieldsWithGetters();
        CheckBox declareFinal = myCbDeclareFinal;
        if (declareFinal != null && declareFinal.isEnabled()) {
            settings.INTRODUCE_PARAMETER_CREATE_FINALS = declareFinal.getValueOrError();
        }
        if (myCbDeleteLocalVariable != null) {
            settings.INTRODUCE_PARAMETER_DELETE_LOCAL_VARIABLE = myCbDeleteLocalVariableState;
        }
        CheckBox useInitializer = myCbUseInitializer;
        if (useInitializer != null) {
            settings.INTRODUCE_PARAMETER_USE_INITIALIZER = useInitializer.getValueOrError();
        }

        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        if (manager != null) {
            manager.nameSelected();
        }

        boolean isDeleteLocalVariable = false;
        PsiExpression parameterInitializer = myExpression;
        PsiLocalVariable localVar = myLocalVar;
        if (localVar != null) {
            if (isUseInitializer()) {
                parameterInitializer = localVar.getInitializer();
            }
            isDeleteLocalVariable = isDeleteLocalVariable();
        }

        IntroduceParameterProcessor processor = new IntroduceParameterProcessor(
            myProject, myMethodToReplaceIn, myMethodToSearchFor,
            parameterInitializer, myExpression,
            localVar, isDeleteLocalVariable,
            getParameterName(), isReplaceAllOccurences(),
            getReplaceFieldsWithGetters(), isDeclareFinal(), isGenerateDelegate(), getSelectedType(), getParametersToRemove()
        );
        invokeRefactoring(processor);
    }

    @Override
    protected void canRun() throws ConfigurationException {
        String name = getParameterName();
        if (!PsiNameHelper.getInstance(myProject).isIdentifier(name)) {
            throw new ConfigurationException(JavaRefactoringLocalize.introduceParameterErrorInvalidParameterName(name));
        }
    }
}
