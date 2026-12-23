/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package com.intellij.java.impl.refactoring.extractMethodObject;

import com.intellij.java.analysis.impl.refactoring.extractMethod.InputVariables;
import com.intellij.java.analysis.impl.refactoring.util.VariableData;
import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.extractMethod.AbstractExtractDialog;
import com.intellij.java.impl.refactoring.util.UnifiedParameterTablePanel;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiFormatUtil;
import com.intellij.java.language.util.VisibilityUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.disposer.Disposable;
import consulo.java.localize.JavaRefactoringLocalize;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.ConflictsDialogDescriptor;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.RadioButton;
import consulo.ui.RadioGroup;
import consulo.ui.Size2D;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.collection.MultiMap;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class ExtractMethodObjectDialog extends RefactoringDialogDescriptor implements AbstractExtractDialog {
    private final PsiType myReturnType;
    private final @Nullable PsiTypeParameterList myTypeParameterList;
    private final PsiType[] myExceptions;
    private final boolean myStaticFlag;
    private final boolean myCanBeStatic;
    private final PsiElement[] myElementsToExtract;
    private final boolean myMultipleExitPoints;

    private final InputVariables myVariableData;
    private final PsiClass myTargetClass;
    private final boolean myWasStatic;
    private final boolean myCanBeVarargs;

    private @Nullable RadioGroup<Boolean> myKindGroup;
    private @Nullable EditorBox mySignatureArea;
    private @Nullable CheckBox myCbMakeStatic;
    private @Nullable CheckBox myCbMakeVarargs;
    private @Nullable CheckBox myCbMakeVarargsAnonymous;
    private @Nullable RadioGroup<String> myVisibilityGroup;
    private @Nullable EditorBox myInnerClassName;
    private @Nullable EditorBox myMethodName;
    private final List<Component> myInnerClassComponents = new ArrayList<>();
    private final List<Component> myAnonymousClassComponents = new ArrayList<>();
    private @Nullable DockLayout myParametersTableContainer;
    private VariableData[] myInputVariables = new VariableData[0];
    private boolean myOK;

    public ExtractMethodObjectDialog(
        Project project,
        PsiClass targetClass,
        InputVariables inputVariables,
        PsiType returnType,
        @Nullable PsiTypeParameterList typeParameterList,
        PsiType[] exceptions,
        boolean isStatic,
        boolean canBeStatic,
        PsiElement[] elementsToExtract,
        boolean multipleExitPoints
    ) {
        super(project, ExtractMethodObjectProcessor.REFACTORING_NAME);
        myTargetClass = targetClass;
        myReturnType = returnType;
        myTypeParameterList = typeParameterList;
        myExceptions = exceptions;
        myStaticFlag = isStatic;
        myCanBeStatic = canBeStatic;
        myElementsToExtract = elementsToExtract;
        myMultipleExitPoints = multipleExitPoints;

        boolean canBeVarargs = false;
        for (VariableData data : inputVariables.getInputVariables()) {
            canBeVarargs |= data.type instanceof PsiArrayType;
        }
        canBeVarargs |= inputVariables.isFoldable() && inputVariables.isFoldingSelectedByDefault();
        myWasStatic = canBeVarargs;
        myCanBeVarargs = canBeVarargs;

        myVariableData = inputVariables;
    }

    @Override
    protected boolean hasPreviewButton() {
        return false;
    }

    @Override
    public String getHelpId() {
        return HelpID.EXTRACT_METHOD_OBJECT;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#com.intellij.refactoring.extractMethodObject.ExtractMethodObjectDialog";
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(600, 620);
    }

    @Override
    public boolean isMakeStatic() {
        if (myStaticFlag) {
            return true;
        }
        if (!myCanBeStatic) {
            return false;
        }
        return isSelected(myCbMakeStatic);
    }

    @Override
    public boolean isChainedConstructor() {
        return false;
    }

    @Override
    public @Nullable PsiType getReturnType() {
        return null;
    }

    @Override
    public String getChosenMethodName() {
        return createInnerClass() ? getText(myInnerClassName) : getText(myMethodName);
    }

    @Override
    public VariableData[] getChosenParameters() {
        return myInputVariables;
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myInnerClassName;
    }

    @Override
    @RequiredUIAccess
    public CompletableFuture<Boolean> showAndGetAsync() {
        return showAsync().handle((value, error) -> error == null && value != null && myOK);
    }

    private static String getText(@Nullable EditorBox box) {
        String text = box == null ? null : box.getValue();
        return text == null ? "" : text;
    }

    private static boolean isSelected(@Nullable CheckBox checkBox) {
        return checkBox != null && checkBox.getValueOrError();
    }

    @Override
    @RequiredUIAccess
    @RequiredReadAction
    protected Component createContentComponent(Disposable uiDisposable) {
        RadioGroup<Boolean> kindGroup = RadioGroup.create();
        myKindGroup = kindGroup;
        RadioButton innerClassRb = kindGroup.newButton(JavaRefactoringLocalize.extractMethodObjectCreateInnerClass(), Boolean.TRUE);
        RadioButton anonymousRb = kindGroup.newButton(JavaRefactoringLocalize.extractMethodObjectCreateAnonymousClass(), Boolean.FALSE);
        anonymousRb.setEnabled(!myMultipleExitPoints);
        kindGroup.setValue(Boolean.TRUE);

        EditorBox innerClassName = createNameBox();
        myInnerClassName = innerClassName;
        EditorBox methodName = createNameBox();
        myMethodName = methodName;

        RadioGroup<String> visibilityGroup = RadioGroup.create();
        myVisibilityGroup = visibilityGroup;
        HorizontalLayout visibilityPanel = HorizontalLayout.create();
        Label visibilityLabel = Label.create(JavaRefactoringLocalize.extractMethodObjectInnerClassVisibility());
        visibilityPanel.add(visibilityLabel);
        myInnerClassComponents.add(visibilityLabel);
        addVisibility(visibilityPanel, visibilityGroup, JavaRefactoringLocalize.extractMethodObjectInnerVisibilityPrivate(), PsiModifier.PRIVATE);
        addVisibility(visibilityPanel, visibilityGroup, JavaRefactoringLocalize.extractMethodObjectInnerVisibilityProtected(), PsiModifier.PROTECTED);
        addVisibility(visibilityPanel, visibilityGroup, JavaRefactoringLocalize.extractMethodObjectInnerVisibilityPackageLocal(), PsiModifier.PACKAGE_LOCAL);
        addVisibility(visibilityPanel, visibilityGroup, JavaRefactoringLocalize.extractMethodObjectInnerVisibilityPublic(), PsiModifier.PUBLIC);
        visibilityGroup.setValue(PsiModifier.PRIVATE);
        visibilityGroup.addValueListener(value -> updateSignature());

        CheckBox makeVarargs = CheckBox.create(JavaRefactoringLocalize.extractMethodObjectInnerMakeVarargsOption(), myWasStatic);
        makeVarargs.setVisible(myCanBeVarargs);
        makeVarargs.addValueListener(event -> updateSignature());
        myCbMakeVarargs = makeVarargs;

        CheckBox makeStatic = CheckBox.create(JavaRefactoringLocalize.extractMethodObjectInnerMakeStaticOption());
        if (myStaticFlag || myCanBeStatic) {
            makeStatic.setEnabled(!myStaticFlag);
            makeStatic.setValue(myStaticFlag);
            makeStatic.addValueListener(event -> updateSignature());
        }
        else {
            makeStatic.setValue(false);
            makeStatic.setEnabled(false);
        }
        myCbMakeStatic = makeStatic;

        CheckBox makeVarargsAnonymous = CheckBox.create(JavaRefactoringLocalize.extractMethodObjectAnonymousMakeVarargsOption(), myWasStatic);
        makeVarargsAnonymous.setVisible(myCanBeVarargs);
        makeVarargsAnonymous.addValueListener(event -> updateSignature());
        myCbMakeVarargsAnonymous = makeVarargsAnonymous;

        Component innerClassForm = FormBuilder.create()
            .addLabeled(JavaRefactoringLocalize.extractMethodObjectClassName(), innerClassName)
            .build();
        HorizontalLayout innerClassOptions = HorizontalLayout.create(Space.LARGE);
        innerClassOptions.add(makeVarargs);
        innerClassOptions.add(makeStatic);
        myInnerClassComponents.add(innerClassName);
        myInnerClassComponents.add(makeVarargs);

        Component anonymousForm = FormBuilder.create()
            .addLabeled(JavaRefactoringLocalize.extractMethodObjectMethodName(), methodName)
            .build();
        myAnonymousClassComponents.add(methodName);
        myAnonymousClassComponents.add(makeVarargsAnonymous);

        VerticalLayout innerClassPanel = VerticalLayout.create();
        innerClassPanel.add(innerClassForm);
        innerClassPanel.add(visibilityPanel);
        innerClassPanel.add(innerClassOptions);
        innerClassPanel.paddingBuilder().leftSet(Space.LARGE).apply();

        VerticalLayout anonymousPanel = VerticalLayout.create();
        anonymousPanel.add(anonymousForm);
        anonymousPanel.add(makeVarargsAnonymous);
        anonymousPanel.paddingBuilder().leftSet(Space.LARGE).apply();

        CheckBox fold = CheckBox.create(RefactoringLocalize.declareFoldedParameters(), myVariableData.isFoldingSelectedByDefault());
        fold.setVisible(myVariableData.isFoldable());
        myVariableData.setFoldingAvailable(fold.getValueOrError());
        myInputVariables = myVariableData.getInputVariables().toArray(new VariableData[0]);
        fold.addValueListener(event -> {
            myVariableData.setFoldingAvailable(fold.getValueOrError());
            myInputVariables = myVariableData.getInputVariables().toArray(new VariableData[0]);
            createParametersPanel();
            updateSignature();
            updateVarargsEnabled();
        });

        DockLayout parametersHolder = DockLayout.create();
        myParametersTableContainer = parametersHolder;
        createParametersPanel();

        EditorBox signature = myProject.getApplication()
            .getInstance(EditorBoxBuilderFactory.class)
            .create(myProject)
            .viewer()
            .multiline()
            .fileType(JavaFileType.INSTANCE)
            .build();
        signature.setSize(new Size2D(-1, 120));
        mySignatureArea = signature;

        kindGroup.addValueListener(value -> {
            enable(createInnerClass());
            updateSignature();
        });

        VerticalLayout north = VerticalLayout.create();
        north.add(innerClassRb);
        north.add(innerClassPanel);
        north.add(anonymousRb);
        north.add(anonymousPanel);
        north.add(fold);

        DockLayout root = DockLayout.create();
        root.top(north);
        root.center(LabeledLayout.create(JavaRefactoringLocalize.extractMethodObjectParameters(), parametersHolder));
        root.bottom(LabeledLayout.create(JavaRefactoringLocalize.extractMethodObjectSignaturePreview(), signature));

        updateVarargsEnabled();
        enable(true);
        return root;
    }

    @RequiredUIAccess
    private EditorBox createNameBox() {
        EditorBox box = myProject.getApplication()
            .getInstance(EditorBoxBuilderFactory.class)
            .create(myProject)
            .fileType(JavaFileType.INSTANCE)
            .build();
        box.addValueListener(event -> update());
        return box;
    }

    @RequiredUIAccess
    private void addVisibility(HorizontalLayout panel, RadioGroup<String> group, LocalizeValue text, String modifier) {
        RadioButton button = group.newButton(text, modifier);
        panel.add(button);
        myInnerClassComponents.add(button);
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        MultiMap<PsiElement, LocalizeValue> conflicts = new MultiMap<>();
        if (createInnerClass()) {
            String innerClassName = getText(myInnerClassName);
            PsiClass innerClass = myTargetClass.findInnerClassByName(innerClassName, false);
            if (innerClass != null) {
                conflicts.putValue(
                    innerClass,
                    JavaRefactoringLocalize.refactoringExtractMethodInnerClassDefined(innerClassName, myTargetClass.getName())
                );
            }
        }
        if (conflicts.isEmpty()) {
            okAfterConflicts();
            return;
        }

        UIAccess uiAccess = UIAccess.current();
        ConflictsDialogDescriptor conflictsDialog = new ConflictsDialogDescriptor(myProject, conflicts);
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
        CheckBox makeVarargsCb = createInnerClass() ? myCbMakeVarargs : myCbMakeVarargsAnonymous;
        if (isSelected(makeVarargsCb) && myInputVariables.length > 0) {
            VariableData data = myInputVariables[myInputVariables.length - 1];
            if (data.type instanceof PsiArrayType arrayType) {
                data.type = new PsiEllipsisType(arrayType.getComponentType());
            }
        }
        myOK = true;
        closeOKAction();
    }

    @RequiredUIAccess
    private void updateVarargsEnabled() {
        boolean enabled = myInputVariables.length > 0 && myInputVariables[myInputVariables.length - 1].type instanceof PsiArrayType;
        CheckBox makeVarargs = createInnerClass() ? myCbMakeVarargs : myCbMakeVarargsAnonymous;
        if (makeVarargs != null) {
            makeVarargs.setEnabled(enabled);
        }
    }

    @RequiredUIAccess
    private void update() {
        CheckBox makeStatic = myCbMakeStatic;
        if (makeStatic != null) {
            makeStatic.setEnabled(createInnerClass() && myCanBeStatic && !myStaticFlag);
        }
        updateSignature();
        validateButtons();
    }

    @Override
    protected boolean areButtonsValid() {
        return PsiNameHelper.getInstance(myProject).isIdentifier(getChosenMethodName());
    }

    @Override
    public @Nullable String getVisibility() {
        RadioGroup<String> visibilityGroup = myVisibilityGroup;
        return visibilityGroup == null ? null : visibilityGroup.getValue();
    }

    @RequiredUIAccess
    private void enable(boolean innerClassSelected) {
        for (Component component : myInnerClassComponents) {
            component.setEnabled(innerClassSelected);
        }
        for (Component component : myAnonymousClassComponents) {
            component.setEnabled(!innerClassSelected);
        }
        updateVarargsEnabled();
        update();
    }

    @RequiredUIAccess
    @RequiredReadAction
    private void createParametersPanel() {
        DockLayout holder = myParametersTableContainer;
        if (holder == null) {
            return;
        }
        UnifiedParameterTablePanel panel = new UnifiedParameterTablePanel(myProject, myInputVariables, myElementsToExtract) {
            @Override
            @RequiredUIAccess
            protected void updateSignature() {
                myInputVariables = getVariableData();
                updateVarargsEnabled();
                ExtractMethodObjectDialog.this.updateSignature();
            }

            @Override
            protected boolean isUsedAfter(PsiVariable variable) {
                return ExtractMethodObjectDialog.this.isUsedAfter(variable);
            }
        };
        holder.center(panel.createComponent());
    }

    protected boolean isUsedAfter(PsiVariable variable) {
        return false;
    }

    @RequiredUIAccess
    protected void updateSignature() {
        EditorBox signature = mySignatureArea;
        if (signature == null) {
            return;
        }
        signature.setValue(getSignature().toString());
    }

    protected StringBuilder getSignature() {
        String indent = "    ";
        StringBuilder buffer = new StringBuilder();
        String visibilityString = VisibilityUtil.getVisibilityString(getVisibility());
        if (createInnerClass()) {
            buffer.append(visibilityString);
            if (buffer.length() > 0) {
                buffer.append(" ");
            }
            if (isMakeStatic()) {
                buffer.append("static ");
            }
            buffer.append("class ");
            buffer.append(getText(myInnerClassName));
            if (myTypeParameterList != null) {
                buffer.append(myTypeParameterList.getText());
                buffer.append(" ");
            }
            buffer.append("{\n");
            buffer.append(indent);
            buffer.append("public ");
            buffer.append(getText(myInnerClassName));
            methodSignature(indent, buffer);
            buffer.append("\n}");
        }
        else {
            buffer.append("new Object(){\n");
            buffer.append(indent);
            buffer.append("private ");
            buffer.append(PsiFormatUtil.formatType(myReturnType, 0, PsiSubstitutor.EMPTY));
            buffer.append(" ");
            buffer.append(getText(myMethodName));
            methodSignature(indent, buffer);
            buffer.append("\n}.");
            buffer.append(getText(myMethodName));
            buffer.append("(");
            buffer.append(StringUtil.join(myInputVariables, variableData -> variableData.name, ", "));
            buffer.append(")");
        }

        return buffer;
    }

    private void methodSignature(String indent, StringBuilder buffer) {
        buffer.append("(");
        int count = 0;
        for (int i = 0; i < myInputVariables.length; i++) {
            VariableData data = myInputVariables[i];
            if (!data.passAsParameter) {
                continue;
            }

            PsiType type = data.type;
            if (i == myInputVariables.length - 1 && type instanceof PsiArrayType arrayType
                && ((createInnerClass() && isSelected(myCbMakeVarargs))
                || (!createInnerClass() && isSelected(myCbMakeVarargsAnonymous)))) {
                type = new PsiEllipsisType(arrayType.getComponentType());
            }

            String typeText = type.getPresentableText();
            if (count > 0) {
                buffer.append(", ");
            }
            buffer.append("\n");
            buffer.append(indent);
            buffer.append(typeText);
            buffer.append(" ");
            buffer.append(data.name);
            count++;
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
        buffer.append("{}");
    }

    public boolean createInnerClass() {
        RadioGroup<Boolean> kindGroup = myKindGroup;
        return kindGroup == null || !Boolean.FALSE.equals(kindGroup.getValue());
    }
}
