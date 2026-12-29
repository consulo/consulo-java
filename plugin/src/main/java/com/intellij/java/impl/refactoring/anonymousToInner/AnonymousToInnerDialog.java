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
package com.intellij.java.impl.refactoring.anonymousToInner;

import com.intellij.java.analysis.impl.refactoring.util.VariableData;
import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.util.RefactoringMessageUtil;
import com.intellij.java.impl.refactoring.util.UnifiedParameterTablePanel;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.CommonClassNames;
import com.intellij.java.language.psi.PsiAnonymousClass;
import com.intellij.java.language.psi.PsiArrayType;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiClassType;
import com.intellij.java.language.psi.PsiNameHelper;
import com.intellij.java.language.psi.PsiType;
import com.intellij.java.language.psi.PsiVariable;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import com.intellij.java.language.psi.util.TypeConversionUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.NameSuggestionsBox;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.ui.EditorBox;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

class AnonymousToInnerDialog extends RefactoringDialogDescriptor {
    private final PsiAnonymousClass myAnonClass;
    private final boolean myShowCanBeStatic;

    private @Nullable EditorBox myNameField;
    private final VariableData[] myVariableData;
    private final Map<PsiVariable, VariableInfo> myVariableToInfoMap = new HashMap<>();
    private @Nullable CheckBox myCbMakeStatic;

    @RequiredReadAction
    public AnonymousToInnerDialog(Project project, PsiAnonymousClass anonClass, VariableInfo[] variableInfos, boolean showCanBeStatic) {
        super(project, RefactoringLocalize.anonymoustoinnerRefactoringName());
        myAnonClass = anonClass;
        myShowCanBeStatic = showCanBeStatic;

        for (VariableInfo info : variableInfos) {
            myVariableToInfoMap.put(info.variable, info);
        }
        myVariableData = new VariableData[variableInfos.length];

        JavaCodeStyleManager codeStyleManager = JavaCodeStyleManager.getInstance(myProject);
        for (int idx = 0; idx < variableInfos.length; idx++) {
            VariableInfo info = variableInfos[idx];
            String name = info.variable.getName();
            VariableKind kind = codeStyleManager.getVariableKind(info.variable);
            name = codeStyleManager.variableNameToPropertyName(name, kind);
            name = codeStyleManager.propertyNameToVariableName(name, VariableKind.PARAMETER);
            VariableData data = new VariableData(info.variable);
            data.name = name;
            data.passAsParameter = true;
            myVariableData[idx] = data;
        }
    }

    /**
     * @return whether the user pressed OK - read the result with {@link #getClassName()}, {@link #getVariableInfos()} and
     * {@link #isMakeStatic()}
     */
    @RequiredUIAccess
    public CompletableFuture<Boolean> showAndGetAsync() {
        return showAsync().handle((value, error) -> error == null && value != null);
    }

    @Override
    protected boolean hasPreviewButton() {
        return false;
    }

    @Override
    public String getHelpId() {
        return HelpID.ANONYMOUS_TO_INNER;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#com.intellij.refactoring.anonymousToInner.AnonymousToInnerDialog";
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(520, 380);
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myNameField;
    }

    public boolean isMakeStatic() {
        CheckBox makeStatic = myCbMakeStatic;
        return makeStatic != null && makeStatic.getValueOrError();
    }

    public String getClassName() {
        EditorBox nameField = myNameField;
        String name = nameField == null ? null : nameField.getValue();
        return name == null ? "" : name;
    }

    public VariableInfo[] getVariableInfos() {
        JavaCodeStyleManager codeStyleManager = JavaCodeStyleManager.getInstance(myProject);
        VariableInfo[] infos = new VariableInfo[myVariableData.length];
        for (int idx = 0; idx < myVariableData.length; idx++) {
            VariableData data = myVariableData[idx];
            VariableInfo info = myVariableToInfoMap.get(data.variable);

            info.passAsParameter = data.passAsParameter;
            info.parameterName = data.name;
            String propertyName = codeStyleManager.variableNameToPropertyName(data.name, VariableKind.PARAMETER);
            info.fieldName = codeStyleManager.propertyNameToVariableName(propertyName, VariableKind.FIELD);

            infos[idx] = info;
        }
        return infos;
    }

    @Override
    @RequiredReadAction
    protected void canRun() throws ConfigurationException {
        String innerClassName = getClassName();
        if ("".equals(innerClassName)) {
            throw new ConfigurationException(RefactoringLocalize.anonymoustoinnerNoInnerClassName());
        }
        if (!PsiNameHelper.getInstance(myProject).isIdentifier(innerClassName)) {
            throw new ConfigurationException(LocalizeValue.ofNullable(RefactoringMessageUtil.getIncorrectIdentifierMessage(innerClassName)));
        }
        if (AnonymousToInnerHandler.findTargetContainer(myAnonClass) instanceof PsiClass targetClass) {
            for (PsiClass innerClass : targetClass.getInnerClasses()) {
                if (innerClassName.equals(innerClass.getName())) {
                    throw new ConfigurationException(RefactoringLocalize.innerClassExists(innerClassName, targetClass.getName()));
                }
            }
        }
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        closeOKAction();
    }

    @Override
    @RequiredUIAccess
    @RequiredReadAction
    protected Component createContentComponent(Disposable uiDisposable) {
        EditorBox nameField = NameSuggestionsBox.create(myProject, suggestNames(), JavaFileType.INSTANCE);
        nameField.addValueListener(event -> validateButtons());
        myNameField = nameField;

        VerticalLayout north = VerticalLayout.create();
        north.add(FormBuilder.create().addLabeled(RefactoringLocalize.anonymoustoinnerClassNameLabelText(), nameField).build());
        if (!myShowCanBeStatic) {
            CheckBox makeStatic = CheckBox.create(RefactoringLocalize.anonymoustoinnerMakeClassStaticCheckboxText(), true);
            myCbMakeStatic = makeStatic;
            north.add(makeStatic);
        }

        UnifiedParameterTablePanel parameterPanel = new UnifiedParameterTablePanel(myProject, myVariableData, myAnonClass) {
            @Override
            @RequiredUIAccess
            protected void updateSignature() {
            }
        };

        DockLayout root = DockLayout.create();
        root.top(north);
        root.center(LabeledLayout.create(
            RefactoringLocalize.anonymoustoinnerParametersPanelBorderTitle(),
            parameterPanel.createComponent(),
            LabeledLayoutStyle.NO_INDENT
        ));
        return root;
    }

    @RequiredReadAction
    private String[] suggestNames() {
        String name = myAnonClass.getBaseClassReference().getReferenceName();
        PsiType[] typeParameters = myAnonClass.getBaseClassReference().getTypeParameters();
        if (typeParameters.length > 0) {
            String prefix = StringUtil.join(typeParameters, psiType -> {
                PsiType type = psiType;
                if (psiType instanceof PsiClassType) {
                    type = TypeConversionUtil.erasure(psiType);
                }
                if (type == null || type.equalsToText(CommonClassNames.JAVA_LANG_OBJECT)) {
                    return "";
                }
                if (type instanceof PsiArrayType) {
                    type = type.getDeepComponentType();
                }
                return StringUtil.getShortName(type.getPresentableText());
            }, "");
            return new String[]{prefix + name, "My" + name};
        }
        return new String[]{"My" + name};
    }
}
