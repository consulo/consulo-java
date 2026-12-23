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
package com.intellij.java.impl.refactoring.inheritanceToDelegation;

import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.impl.refactoring.ui.ClassCellRenderer;
import com.intellij.java.impl.refactoring.ui.UnifiedMemberSelectionPanel;
import com.intellij.java.impl.refactoring.ui.UnifiedMemberSelectionTable;
import com.intellij.java.impl.refactoring.util.classMembers.InterfaceMemberDependencyGraph;
import com.intellij.java.impl.refactoring.util.classMembers.MemberInfo;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiMember;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiNameHelper;
import com.intellij.java.language.psi.PsiType;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import consulo.annotation.access.RequiredReadAction;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.java.localize.JavaRefactoringLocalize;
import consulo.language.editor.refactoring.classMember.MemberInfoChange;
import consulo.language.editor.refactoring.classMember.MemberInfoModel;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.SuggestedNameInfo;
import consulo.language.editor.refactoring.ui.NameSuggestionsBox;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.ui.EditorComboBox;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class InheritanceToDelegationDialog extends RefactoringDialogDescriptor {
    private final PsiClass[] mySuperClasses;
    private final PsiClass myClass;
    private final Map<PsiClass, Collection<MemberInfo>> myBasesToMemberInfos;

    private @Nullable EditorComboBox myFieldNameField;
    private @Nullable EditorComboBox myInnerClassNameField;
    private @Nullable CheckBox myCbGenerateGetter;
    private @Nullable UnifiedMemberSelectionPanel myMemberSelectionPanel;
    private @Nullable ComboBox<PsiClass> myClassCombo;

    public InheritanceToDelegationDialog(
        Project project,
        PsiClass aClass,
        PsiClass[] superClasses,
        Map<PsiClass, Collection<MemberInfo>> basesToMemberInfos
    ) {
        super(project, RefactoringLocalize.replaceInheritanceWithDelegationTitle());
        myClass = aClass;
        mySuperClasses = superClasses;
        myBasesToMemberInfos = basesToMemberInfos;
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myFieldNameField;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#com.intellij.refactoring.inheritanceToDelegation.InheritanceToDelegationDialog";
    }

    @Override
    public String getHelpId() {
        return HelpID.INHERITANCE_TO_DELEGATION;
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(620, 560);
    }

    public String getFieldName() {
        return getText(myFieldNameField);
    }

    public @Nullable String getInnerClassName() {
        EditorComboBox innerClassNameField = myInnerClassNameField;
        return innerClassNameField != null ? getText(innerClassNameField) : null;
    }

    private static String getText(@Nullable EditorComboBox field) {
        String text = field == null ? null : field.getValue();
        return text == null ? "" : text;
    }

    public boolean isGenerateGetter() {
        CheckBox generateGetter = myCbGenerateGetter;
        return generateGetter != null && generateGetter.getValueOrError();
    }

    @Override
    protected void canRun() throws ConfigurationException {
        String fieldName = getFieldName();
        PsiNameHelper helper = PsiNameHelper.getInstance(myProject);
        if (!helper.isIdentifier(fieldName)) {
            throw new ConfigurationException(JavaRefactoringLocalize.inheritanceToDelegationErrorInvalidFieldName(fieldName));
        }
        EditorComboBox innerClassNameField = myInnerClassNameField;
        if (innerClassNameField != null && innerClassNameField.isVisible()) {
            String className = getText(innerClassNameField);
            if (!helper.isIdentifier(className)) {
                throw new ConfigurationException(JavaRefactoringLocalize.inheritanceToDelegationErrorInvalidInnerClassName(className));
            }
        }
    }

    public Collection<MemberInfo> getSelectedMemberInfos() {
        UnifiedMemberSelectionPanel memberSelectionPanel = myMemberSelectionPanel;
        return memberSelectionPanel == null ? Collections.emptyList() : memberSelectionPanel.getTable().getSelectedMemberInfos();
    }

    public PsiClass getSelectedTargetClass() {
        ComboBox<PsiClass> classCombo = myClassCombo;
        PsiClass value = classCombo == null ? null : classCombo.getValue();
        return value == null ? mySuperClasses[0] : value;
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        JavaRefactoringSettings.getInstance().INHERITANCE_TO_DELEGATION_DELEGATE_OTHER = isGenerateGetter();

        Collection<MemberInfo> selectedMemberInfos = getSelectedMemberInfos();
        List<PsiClass> implementedInterfaces = new ArrayList<>();
        List<PsiMethod> delegatedMethods = new ArrayList<>();

        for (MemberInfo memberInfo : selectedMemberInfos) {
            PsiElement member = memberInfo.getMember();
            if (member instanceof PsiClass psiClass && Boolean.FALSE.equals(memberInfo.getOverrides())) {
                implementedInterfaces.add(psiClass);
            }
            else if (member instanceof PsiMethod method) {
                delegatedMethods.add(method);
            }
        }
        invokeRefactoring(new InheritanceToDelegationProcessor(
            myProject,
            myClass,
            getSelectedTargetClass(),
            getFieldName(),
            getInnerClassName(),
            implementedInterfaces.toArray(new PsiClass[0]),
            delegatedMethods.toArray(new PsiMethod[0]),
            isGenerateGetter(),
            isGenerateGetter()
        ));
    }

    @Override
    @RequiredUIAccess
    @RequiredReadAction
    protected Component createContentComponent(Disposable uiDisposable) {
        ComboBox<PsiClass> classCombo = ComboBox.create(mySuperClasses);
        classCombo.setRenderer((presentation, item) -> ClassCellRenderer.render(presentation, item.getValue()));
        classCombo.setValue(mySuperClasses[0]);
        myClassCombo = classCombo;

        EditorComboBox fieldNameField = NameSuggestionsBox.createComboBox(myProject, List.of(), JavaFileType.INSTANCE);
        fieldNameField.addValueListener(event -> validateButtons());
        myFieldNameField = fieldNameField;

        EditorComboBox innerClassNameField = NameSuggestionsBox.createComboBox(myProject, List.of(), JavaFileType.INSTANCE);
        innerClassNameField.addValueListener(event -> validateButtons());
        myInnerClassNameField = innerClassNameField;

        boolean innerClassNeeded = false;
        for (PsiClass superClass : mySuperClasses) {
            innerClassNeeded |= InheritanceToDelegationUtil.isInnerClassNeeded(myClass, superClass);
        }

        FormBuilder names = FormBuilder.create().addLabeled(RefactoringLocalize.fieldName(), fieldNameField);
        if (innerClassNeeded) {
            names.addLabeled(RefactoringLocalize.innerClassName(), innerClassNameField);
        }
        else {
            innerClassNameField.setVisible(false);
        }

        VerticalLayout north = VerticalLayout.create();
        north.add(Label.create(RefactoringLocalize.replaceInheritanceFrom()));
        north.add(classCombo);
        north.add(names.build());

        UnifiedMemberSelectionPanel memberSelectionPanel =
            new UnifiedMemberSelectionPanel(RefactoringLocalize.delegateMembers(), Collections.emptyList(), LocalizeValue.empty());
        myMemberSelectionPanel = memberSelectionPanel;
        MyMemberInfoModel memberInfoModel = new MyMemberInfoModel();
        UnifiedMemberSelectionTable table = memberSelectionPanel.getTable();
        table.setMemberInfoModel(memberInfoModel);
        table.addMemberInfoChangeListener(memberInfoModel);

        CheckBox generateGetter = CheckBox.create(
            RefactoringLocalize.generateGetterForDelegatedComponent(),
            JavaRefactoringSettings.getInstance().INHERITANCE_TO_DELEGATION_DELEGATE_OTHER
        );
        myCbGenerateGetter = generateGetter;

        classCombo.addValueListener(event -> updateTargetClass());
        updateTargetClass();

        DockLayout root = DockLayout.create();
        root.top(north);
        root.center(memberSelectionPanel.getComponent());
        root.bottom(generateGetter);
        return root;
    }

    @RequiredUIAccess
    private void updateTargetClass() {
        PsiClass targetClass = getSelectedTargetClass();
        PsiType superType = JavaPsiFacade.getInstance(myProject).getElementFactory().createType(targetClass);
        SuggestedNameInfo suggestedNameInfo =
            JavaCodeStyleManager.getInstance(myProject).suggestVariableName(VariableKind.FIELD, null, null, superType);
        setSuggestions(myFieldNameField, List.of(suggestedNameInfo.names));
        EditorComboBox innerClassNameField = myInnerClassNameField;
        if (innerClassNameField != null) {
            innerClassNameField.setEnabled(InheritanceToDelegationUtil.isInnerClassNeeded(myClass, targetClass));
            setSuggestions(innerClassNameField, List.of("My" + targetClass.getName()));
        }

        UnifiedMemberSelectionPanel memberSelectionPanel = myMemberSelectionPanel;
        if (memberSelectionPanel != null) {
            Collection<MemberInfo> memberInfos = myBasesToMemberInfos.get(targetClass);
            memberSelectionPanel.getTable().setMemberInfos(memberInfos == null ? Collections.emptyList() : memberInfos);
            memberSelectionPanel.getTable().fireExternalDataChange();
        }
        validateButtons();
    }

    @RequiredUIAccess
    private static void setSuggestions(@Nullable EditorComboBox field, List<String> suggestions) {
        if (field == null) {
            return;
        }
        field.setItems(suggestions);
        if (!suggestions.isEmpty()) {
            field.setValue(suggestions.get(0));
        }
    }

    private class MyMemberInfoModel implements MemberInfoModel<PsiMember, MemberInfo> {
        final Map<PsiClass, InterfaceMemberDependencyGraph> myGraphs;

        public MyMemberInfoModel() {
            myGraphs = new HashMap<>();
            for (PsiClass superClass : mySuperClasses) {
                myGraphs.put(superClass, new InterfaceMemberDependencyGraph(superClass));
            }
        }

        @Override
        public boolean isMemberEnabled(MemberInfo memberInfo) {
            return !getGraph().getDependent().contains(memberInfo.getMember());
        }

        @Override
        public boolean isCheckedWhenDisabled(MemberInfo member) {
            return true;
        }

        @Override
        public boolean isAbstractEnabled(MemberInfo member) {
            return false;
        }

        @Override
        public boolean isAbstractWhenDisabled(MemberInfo member) {
            return false;
        }

        @Override
        public @Nullable Boolean isFixedAbstract(MemberInfo member) {
            return null;
        }

        @Override
        public int checkForProblems(MemberInfo member) {
            return OK;
        }

        @Override
        public @Nullable String getTooltipText(MemberInfo member) {
            return null;
        }

        @Override
        public void memberInfoChanged(MemberInfoChange<PsiMember, MemberInfo> event) {
            Collection<MemberInfo> changedMembers = event.getChangedMembers();

            for (MemberInfo changedMember : changedMembers) {
                getGraph().memberChanged(changedMember);
            }
        }

        private InterfaceMemberDependencyGraph getGraph() {
            return myGraphs.get(getSelectedTargetClass());
        }
    }
}
