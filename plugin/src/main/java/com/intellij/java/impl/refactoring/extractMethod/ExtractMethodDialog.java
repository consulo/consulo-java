/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package com.intellij.java.impl.refactoring.extractMethod;

import com.intellij.java.analysis.impl.refactoring.extractMethod.InputVariables;
import com.intellij.java.analysis.impl.refactoring.util.VariableData;
import com.intellij.java.impl.refactoring.ui.JavaComboBoxVisibilityPanel;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManagerImpl;
import com.intellij.java.impl.refactoring.util.ConflictsUtil;
import com.intellij.java.impl.refactoring.util.UnifiedParameterTablePanel;
import com.intellij.java.language.codeInsight.Nullability;
import com.intellij.java.language.codeInsight.NullableNotNullManager;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiFormatUtil;
import com.intellij.java.language.psi.util.PsiUtil;
import com.intellij.java.language.psi.util.TypeConversionUtil;
import com.intellij.java.language.util.VisibilityUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.java.localize.JavaRefactoringLocalize;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.ComboBoxVisibilityPanel;
import consulo.language.editor.refactoring.ui.ConflictsDialogDescriptor;
import consulo.language.editor.refactoring.ui.NameSuggestionsBox;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ProjectPropertiesComponent;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Size2D;
import consulo.ui.UIAccess;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.MultiMap;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

public class ExtractMethodDialog extends RefactoringDialogDescriptor implements AbstractExtractDialog {
    private static final String EXTRACT_METHOD_DEFAULT_VISIBILITY = "extract.method.default.visibility";
    public static final String EXTRACT_METHOD_GENERATE_ANNOTATIONS = "extractMethod.generateAnnotations";
    private final PsiType myReturnType;
    private final @Nullable PsiTypeParameterList myTypeParameterList;
    private final PsiType[] myExceptions;
    private final boolean myStaticFlag;
    private final boolean myCanBeStatic;
    private final boolean myCanBeChainedConstructor;
    private final @Nullable Nullability myNullability;
    private final PsiElement[] myElementsToExtract;
    private final @Nullable String myHelpId;

    private @Nullable EditorBox myNameField;
    private @Nullable EditorBox mySignature;
    private @Nullable CheckBox myMakeStatic;
    protected @Nullable CheckBox myMakeVarargs;
    protected @Nullable CheckBox myGenerateAnnotations;
    private @Nullable CheckBox myCbChainedConstructor;
    private @Nullable CheckBox myFoldParameters;

    private final InputVariables myVariableData;
    private final PsiClass myTargetClass;
    private @Nullable ComboBoxVisibilityPanel<String> myVisibilityPanel;

    private boolean myDefaultVisibility = true;
    private boolean myChangingVisibility;

    private @Nullable DockLayout myParametersHolder;
    private VariableData[] myInputVariables = new VariableData[0];
    private @Nullable ComboBox<PsiType> myReturnTypeField;
    private boolean myOK;

    @RequiredUIAccess
    public ExtractMethodDialog(
        Project project,
        PsiClass targetClass,
        InputVariables inputVariables,
        PsiType returnType,
        @Nullable PsiTypeParameterList typeParameterList,
        PsiType[] exceptions,
        boolean isStatic,
        boolean canBeStatic,
        boolean canBeChainedConstructor,
        String title,
        @Nullable String helpId,
        @Nullable Nullability nullability,
        PsiElement[] elementsToExtract
    ) {
        super(project, LocalizeValue.of(title));
        myTargetClass = targetClass;
        myReturnType = returnType;
        myTypeParameterList = typeParameterList;
        myExceptions = exceptions;
        myStaticFlag = isStatic;
        myCanBeStatic = canBeStatic;
        myCanBeChainedConstructor = canBeChainedConstructor;
        myNullability = nullability;
        myElementsToExtract = elementsToExtract;
        myVariableData = inputVariables;
        myHelpId = helpId;
    }

    @Override
    @RequiredUIAccess
    public CompletableFuture<Boolean> showAndGetAsync() {
        return showAsync().handle((value, error) -> error == null && value != null && myOK);
    }

    protected String[] suggestMethodNames() {
        return ArrayUtil.EMPTY_STRING_ARRAY;
    }

    protected boolean areTypesDirected() {
        return true;
    }

    @Override
    protected boolean hasPreviewButton() {
        return false;
    }

    @Override
    public @Nullable String getHelpId() {
        return myHelpId;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "extract.method.dialog";
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(640, 560);
    }

    @Override
    public boolean isMakeStatic() {
        CheckBox makeStatic = myMakeStatic;
        return myStaticFlag || myCanBeStatic && makeStatic != null && makeStatic.getValueOrError();
    }

    @Override
    public boolean isChainedConstructor() {
        CheckBox chainedConstructor = myCbChainedConstructor;
        return chainedConstructor != null && chainedConstructor.getValueOrError();
    }

    @Override
    public String getChosenMethodName() {
        EditorBox nameField = myNameField;
        String name = nameField == null ? null : nameField.getValue();
        return name == null ? "" : name;
    }

    @Override
    public VariableData[] getChosenParameters() {
        return myInputVariables;
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myNameField;
    }

    @Override
    protected void canRun() throws ConfigurationException {
        if (isChainedConstructor()) {
            return;
        }
        String name = getChosenMethodName();
        if (!PsiNameHelper.getInstance(myProject).isIdentifier(name)) {
            throw new ConfigurationException(JavaRefactoringLocalize.extractMethodErrorInvalidMethodName(name));
        }
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        MultiMap<PsiElement, LocalizeValue> conflicts = new MultiMap<>();
        checkMethodConflicts(conflicts);
        if (conflicts.isEmpty()) {
            okAfterConflicts();
            return;
        }

        ConflictsDialogDescriptor conflictsDialog = new ConflictsDialogDescriptor(myProject, conflicts);
        UIAccess uiAccess = UIAccess.current();
        conflictsDialog.showAsync().whenCompleteAsync((ok, error) -> {
            if (Boolean.TRUE.equals(ok)) {
                okAfterConflicts();
            }
            else if (conflictsDialog.isShowConflicts()) {
                closeCancelAction();
            }
        }, uiAccess);
    }

    @RequiredUIAccess
    private void okAfterConflicts() {
        CheckBox makeVarargs = myMakeVarargs;
        if (makeVarargs != null && makeVarargs.getValueOrError()) {
            VariableData data = myInputVariables[myInputVariables.length - 1];
            if (data.type instanceof PsiArrayType arrayType) {
                data.type = new PsiEllipsisType(arrayType.getComponentType());
            }
        }
        PsiMethod containingMethod = getContainingMethod();
        if (containingMethod != null && containingMethod.isPublic()) {
            ProjectPropertiesComponent.getInstance(myProject).setValue(EXTRACT_METHOD_DEFAULT_VISIBILITY, getVisibility());
        }

        CheckBox generateAnnotations = myGenerateAnnotations;
        if (generateAnnotations != null && generateAnnotations.isEnabled()) {
            ProjectPropertiesComponent.getInstance(myProject)
                .setValue(EXTRACT_METHOD_GENERATE_ANNOTATIONS, generateAnnotations.getValueOrError(), true);
        }
        myOK = true;
        closeOKAction();
    }

    @Override
    @RequiredUIAccess
    @RequiredReadAction
    protected Component createContentComponent(Disposable uiDisposable) {
        EditorBox nameField = NameSuggestionsBox.create(myProject, suggestMethodNames(), JavaFileType.INSTANCE);
        nameField.addValueListener(event -> update());
        myNameField = nameField;

        DockLayout namePanel = DockLayout.create();
        Label nameLabel = Label.create(RefactoringLocalize.changesignatureNamePrompt());
        nameLabel.setTarget(nameField);
        namePanel.top(nameLabel);
        namePanel.bottom(nameField);

        ComboBoxVisibilityPanel<String> visibilityPanel = createVisibilityPanel();
        myVisibilityPanel = visibilityPanel;
        DockLayout visibilityAndReturnType = DockLayout.create();
        if (!myTargetClass.isInterface()) {
            visibilityAndReturnType.left(visibilityPanel.getComponent());
        }

        DockLayout returnTypePanel = createReturnTypePanel();
        if (returnTypePanel != null) {
            visibilityAndReturnType.right(returnTypePanel);
        }

        DockLayout visibilityAndName = DockLayout.create();
        visibilityAndName.left(visibilityAndReturnType);
        visibilityAndName.center(namePanel);

        Component options = createOptionsPanel();

        DockLayout parametersHolder = DockLayout.create();
        myParametersHolder = parametersHolder;
        createParametersPanel();

        EditorBox signature = myProject.getApplication()
            .getInstance(EditorBoxBuilderFactory.class)
            .create(myProject)
            .viewer()
            .multiline()
            .fileType(JavaFileType.INSTANCE)
            .build();
        signature.setSize(new Size2D(-1, 100));
        mySignature = signature;

        VerticalLayout north = VerticalLayout.create();
        north.add(visibilityAndName);
        north.add(options);

        DockLayout root = DockLayout.create();
        root.top(north);
        root.center(LabeledLayout.create(RefactoringLocalize.parametersBorderTitle(), parametersHolder));
        root.bottom(LabeledLayout.create(RefactoringLocalize.signaturePreviewBorderTitle(), signature));

        update();
        return root;
    }

    protected boolean isVoidReturn() {
        return false;
    }

    @RequiredUIAccess
    private @Nullable DockLayout createReturnTypePanel() {
        if (TypeConversionUtil.isPrimitiveWrapper(myReturnType) && myNullability == Nullability.NULLABLE) {
            return null;
        }
        TypeSelectorManagerImpl manager = new TypeSelectorManagerImpl(myProject, myReturnType, findOccurrences(), areTypesDirected()) {
            @Override
            public PsiType[] getTypesForAll(boolean direct) {
                PsiType[] types = super.getTypesForAll(direct);
                return !isVoidReturn() ? types : ArrayUtil.prepend(PsiType.VOID, types);
            }
        };
        PsiType[] types = manager.getCurrentTypes();
        if (types.length <= 1) {
            return null;
        }
        ComboBox<PsiType> comboBox = ComboBox.create(types);
        comboBox.setTextRenderer(type -> type == null ? LocalizeValue.empty() : LocalizeValue.of(type.getPresentableText()));
        PsiType preferred = manager.getPreferredType(types);
        comboBox.setValue(isVoidReturn() ? PsiType.VOID : preferred != null ? preferred : types[0]);
        myReturnTypeField = comboBox;

        DockLayout returnTypePanel = DockLayout.create();
        returnTypePanel.top(Label.create(RefactoringLocalize.changesignatureReturnTypePrompt()));
        returnTypePanel.bottom(comboBox);

        comboBox.addValueListener(e -> {
            CheckBox generateAnnotations = myGenerateAnnotations;
            if (generateAnnotations != null) {
                boolean enabled = PsiUtil.resolveClassInType(getReturnType()) != null;
                if (!enabled) {
                    generateAnnotations.setValue(false);
                }
                generateAnnotations.setEnabled(enabled);
            }
            updateSignature();
        });
        return returnTypePanel;
    }

    protected PsiExpression[] findOccurrences() {
        return PsiExpression.EMPTY_ARRAY;
    }

    @RequiredUIAccess
    protected Component createOptionsPanel() {
        VerticalLayout layout = VerticalLayout.create();

        CheckBox makeStatic = CheckBox.create(RefactoringLocalize.declareStaticCheckbox());
        myMakeStatic = makeStatic;
        if (myStaticFlag || myCanBeStatic) {
            makeStatic.setEnabled(!myStaticFlag);
            makeStatic.setValue(myStaticFlag);
            if (myVariableData.hasInstanceFields()) {
                makeStatic.setLabelText(JavaRefactoringLocalize.declareStaticPassFieldsCheckbox());
            }
            makeStatic.addValueListener(e -> {
                if (myVariableData.hasInstanceFields()) {
                    myVariableData.setPassFields(makeStatic.getValueOrError());
                    myInputVariables = myVariableData.getInputVariables().toArray(new VariableData[0]);
                    updateVarargsEnabled();
                    createParametersPanel();
                }
                updateSignature();
            });
            layout.add(makeStatic);
        }
        else {
            makeStatic.setValue(false);
            makeStatic.setEnabled(false);
        }

        CheckBox foldParameters = CheckBox.create(RefactoringLocalize.declareFoldedParameters());
        myFoldParameters = foldParameters;
        foldParameters.setValue(myVariableData.isFoldingSelectedByDefault());
        foldParameters.setVisible(myVariableData.isFoldable());
        myVariableData.setFoldingAvailable(foldParameters.getValueOrError());
        myInputVariables = myVariableData.getInputVariables().toArray(new VariableData[0]);
        foldParameters.addValueListener(e -> {
            myVariableData.setFoldingAvailable(foldParameters.getValueOrError());
            myInputVariables = myVariableData.getInputVariables().toArray(new VariableData[0]);
            updateVarargsEnabled();
            createParametersPanel();
            updateSignature();
        });
        layout.add(foldParameters);

        boolean canBeVarargs = false;
        for (VariableData data : myInputVariables) {
            canBeVarargs |= data.type instanceof PsiArrayType;
        }
        if (myVariableData.isFoldable()) {
            canBeVarargs |= myVariableData.isFoldingSelectedByDefault();
        }

        if (canBeVarargs) {
            CheckBox makeVarargs = CheckBox.create(RefactoringLocalize.declareVarargsCheckbox());
            myMakeVarargs = makeVarargs;
            updateVarargsEnabled();
            makeVarargs.addValueListener(e -> updateSignature());
            makeVarargs.setValue(false);
            layout.add(makeVarargs);
        }

        if (myNullability != null && myNullability != Nullability.UNKNOWN) {
            boolean isSelected =
                ProjectPropertiesComponent.getInstance(myProject).getBoolean(EXTRACT_METHOD_GENERATE_ANNOTATIONS, true);
            CheckBox generateAnnotations = CheckBox.create(JavaRefactoringLocalize.declareGeneratedAnnotations(), isSelected);
            myGenerateAnnotations = generateAnnotations;
            generateAnnotations.addValueListener(e -> updateSignature());
            layout.add(generateAnnotations);
        }

        if (myCanBeChainedConstructor) {
            CheckBox chainedConstructor = CheckBox.create(RefactoringLocalize.extractChainedConstructorCheckbox());
            myCbChainedConstructor = chainedConstructor;
            layout.add(chainedConstructor);
            chainedConstructor.addValueListener(valueEvent -> {
                ComboBoxVisibilityPanel<String> visibilityPanel = myVisibilityPanel;
                if (myDefaultVisibility && visibilityPanel != null) {
                    myChangingVisibility = true;
                    try {
                        if (isChainedConstructor()) {
                            visibilityPanel.setVisibility(VisibilityUtil.getVisibilityModifier(myTargetClass.getModifierList()));
                        }
                        else {
                            visibilityPanel.setVisibility(PsiModifier.PRIVATE);
                        }
                    }
                    finally {
                        myChangingVisibility = false;
                    }
                }
                update();
            });
        }
        return layout;
    }

    @RequiredUIAccess
    private ComboBoxVisibilityPanel<String> createVisibilityPanel() {
        JavaComboBoxVisibilityPanel panel = new JavaComboBoxVisibilityPanel();
        PsiMethod containingMethod = getContainingMethod();
        panel.setVisibility(
            containingMethod != null && containingMethod.isPublic()
                ? ProjectPropertiesComponent.getInstance(myProject).getValue(EXTRACT_METHOD_DEFAULT_VISIBILITY, PsiModifier.PRIVATE)
                : PsiModifier.PRIVATE
        );
        panel.addListener(e -> {
            updateSignature();
            if (!myChangingVisibility) {
                myDefaultVisibility = false;
            }
        });
        return panel;
    }

    private @Nullable PsiMethod getContainingMethod() {
        return PsiTreeUtil.getParentOfType(PsiTreeUtil.findCommonParent(myElementsToExtract), PsiMethod.class);
    }

    @RequiredUIAccess
    private void updateVarargsEnabled() {
        CheckBox makeVarargs = myMakeVarargs;
        if (makeVarargs != null && myInputVariables.length > 0) {
            makeVarargs.setEnabled(myInputVariables[myInputVariables.length - 1].type instanceof PsiArrayType);
        }
    }

    @RequiredUIAccess
    private void update() {
        EditorBox nameField = myNameField;
        if (nameField != null) {
            nameField.setEnabled(!isChainedConstructor());
        }
        CheckBox makeStatic = myMakeStatic;
        if (makeStatic != null) {
            makeStatic.setEnabled(!myStaticFlag && myCanBeStatic && !isChainedConstructor());
        }
        updateSignature();
        validateButtons();
    }

    @Override
    public String getVisibility() {
        ComboBoxVisibilityPanel<String> visibilityPanel = myVisibilityPanel;
        if (myTargetClass.isInterface() || visibilityPanel == null) {
            return myTargetClass.isInterface() ? PsiModifier.PUBLIC : PsiModifier.PRIVATE;
        }
        String visibility = visibilityPanel.getVisibility();
        return visibility == null ? PsiModifier.PRIVATE : visibility;
    }

    protected boolean isOutputVariable(PsiVariable var) {
        return false;
    }

    @RequiredUIAccess
    protected void createParametersPanel() {
        DockLayout parametersHolder = myParametersHolder;
        if (parametersHolder == null) {
            return;
        }
        UnifiedParameterTablePanel panel = new UnifiedParameterTablePanel(myProject, myInputVariables, myElementsToExtract) {
            @Override
            @RequiredUIAccess
            protected void updateSignature() {
                updateVarargsEnabled();
                ExtractMethodDialog.this.updateSignature();
            }

            @Override
            protected boolean areTypesDirected() {
                return ExtractMethodDialog.this.areTypesDirected();
            }

            @Override
            protected boolean isUsedAfter(PsiVariable variable) {
                return isOutputVariable(variable);
            }
        };
        parametersHolder.center(panel.createComponent());
    }

    @RequiredUIAccess
    protected void updateSignature() {
        EditorBox signature = mySignature;
        if (signature != null) {
            signature.setValue(getSignature());
        }
    }

    @RequiredReadAction
    protected String getSignature() {
        StringBuilder buffer = new StringBuilder();
        if (myGenerateAnnotations != null && myGenerateAnnotations.getValueOrError()) {
            NullableNotNullManager nullManager = NullableNotNullManager.getInstance(myProject);
            buffer.append("@");
            buffer.append(StringUtil.getShortName(
                myNullability == Nullability.NULLABLE
                    ? nullManager.getDefaultNullable()
                    : nullManager.getDefaultNotNull()
            ));
            buffer.append("\n");
        }
        String visibilityString = VisibilityUtil.getVisibilityString(getVisibility());
        buffer.append(visibilityString);
        if (buffer.length() > 0) {
            buffer.append(" ");
        }
        if (isMakeStatic() && !isChainedConstructor()) {
            buffer.append("static ");
        }
        if (myTypeParameterList != null) {
            String typeParamsText = myTypeParameterList.getText();
            if (!typeParamsText.isEmpty()) {
                buffer.append(typeParamsText);
                buffer.append(" ");
            }
        }

        if (isChainedConstructor()) {
            buffer.append(myTargetClass.getName());
        }
        else {
            buffer.append(PsiFormatUtil.formatType(
                getReturnType(),
                0,
                PsiSubstitutor.EMPTY
            ));
            buffer.append(" ");
            buffer.append(getChosenMethodName());
        }
        buffer.append("(");

        String indent = StringUtil.repeatSymbol(' ', buffer.length());

        VariableData[] datas = myInputVariables;
        int count = 0;
        for (int i = 0; i < datas.length; i++) {
            VariableData data = datas[i];
            if (data.passAsParameter) {
                //String typeAndModifiers = PsiFormatUtil.formatVariable(data.variable,
                //  PsiFormatUtil.SHOW_MODIFIERS | PsiFormatUtil.SHOW_TYPE);
                PsiType type = data.type;
                if (i == datas.length - 1
                    && type instanceof PsiArrayType arrayType
                    && myMakeVarargs != null
                    && myMakeVarargs.getValueOrError()) {
                    type = new PsiEllipsisType(arrayType.getComponentType());
                }

                String typeText = type.getPresentableText();
                if (count > 0) {
                    buffer.append(",\n");
                    buffer.append(indent);
                }
                buffer.append(typeText);
                buffer.append(" ");
                buffer.append(data.name);
                count++;
            }
        }
        buffer.append(")");
        if (myExceptions.length > 0) {
            buffer.append("\n");
            buffer.append("throws\n");
            for (PsiType exception : myExceptions) {
                buffer.append(indent);
                buffer.append(PsiFormatUtil.formatType(exception, 0, PsiSubstitutor.EMPTY));
                buffer.append("\n");
            }
        }
        return buffer.toString();
    }

    @RequiredReadAction
    protected void checkMethodConflicts(MultiMap<PsiElement, LocalizeValue> conflicts) {
        PsiMethod prototype;
        try {
            PsiElementFactory factory = JavaPsiFacade.getInstance(myProject).getElementFactory();
            prototype = factory.createMethod(getChosenMethodName().trim(), myReturnType);
            if (myTypeParameterList != null) {
                //noinspection RequiredXAction
                prototype.getTypeParameterList().replace(myTypeParameterList);
            }
            for (VariableData data : myInputVariables) {
                if (data.passAsParameter) {
                    prototype.getParameterList().add(factory.createParameter(data.name, data.type));
                }
            }
            // set the modifiers with which the method is supposed to be created
            PsiUtil.setModifierProperty(prototype, PsiModifier.PRIVATE, true);
        }
        catch (IncorrectOperationException e) {
            return;
        }

        ConflictsUtil.checkMethodConflicts(myTargetClass, null, prototype, conflicts);
    }

    @Override
    public PsiType getReturnType() {
        ComboBox<PsiType> returnTypeField = myReturnTypeField;
        PsiType type = returnTypeField == null ? null : returnTypeField.getValue();
        return type != null ? type : myReturnType;
    }
}
