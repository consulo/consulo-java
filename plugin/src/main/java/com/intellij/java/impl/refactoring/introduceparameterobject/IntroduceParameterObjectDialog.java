// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.java.impl.refactoring.introduceparameterobject;

import com.intellij.java.analysis.impl.refactoring.util.VariableData;
import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.PackageWrapper;
import com.intellij.java.impl.refactoring.changeSignature.ParameterInfoImpl;
import com.intellij.java.impl.refactoring.move.moveClassesOrPackages.DestinationFolderComboBox;
import com.intellij.java.impl.refactoring.move.moveClassesOrPackages.UnifiedDestinationFolderComboBox;
import com.intellij.java.impl.refactoring.ui.UnifiedPackageNameReferenceEditorCombo;
import com.intellij.java.impl.refactoring.ui.UnifiedReferenceEditorCombo;
import com.intellij.java.impl.refactoring.util.UnifiedParameterTablePanel;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiJavaFile;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiNameHelper;
import com.intellij.java.language.psi.PsiParameter;
import com.intellij.java.language.psi.PsiParameterList;
import com.intellij.java.language.psi.PsiSubstitutor;
import com.intellij.java.language.psi.util.PsiFormatUtil;
import com.intellij.java.language.psi.util.PsiFormatUtilBase;
import com.intellij.java.language.util.VisibilityUtil;
import com.intellij.java.impl.refactoring.MoveDestination;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.configurable.ConfigurationException;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.disposer.Disposable;
import consulo.java.localize.JavaRefactoringLocalize;
import consulo.language.editor.refactoring.introduceParameterObject.AbstractIntroduceParameterObjectDialog;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.UnifiedAbstractParameterTablePanel;
import consulo.language.editor.ui.EditorComboBox;
import consulo.language.psi.PsiCompiledElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.module.content.ProjectRootManager;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.HasFocus;
import consulo.ui.RadioButton;
import consulo.ui.RadioGroup;
import consulo.ui.TextBox;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class IntroduceParameterObjectDialog
    extends AbstractIntroduceParameterObjectDialog<PsiMethod, ParameterInfoImpl, JavaIntroduceParameterObjectClassDescriptor, VariableData> {
    private static final String RECENTS_KEY = "IntroduceParameterObject.RECENTS_KEY";
    private static final String EXISTING_KEY = "IntroduceParameterObject.EXISTING_KEY";

    private enum Kind {
        NEW_CLASS,
        INNER_CLASS,
        EXISTING_CLASS
    }

    private final Set<PsiParameter> mySelectedParameters;

    private @Nullable RadioGroup<Kind> myKindGroup;
    private @Nullable TextBox myClassNameField;
    private @Nullable EditorComboBox myPackageField;
    private @Nullable UnifiedDestinationFolderComboBox myDestinationCb;
    private @Nullable TextBox myInnerClassNameField;
    private @Nullable EditorComboBox myExistingClassField;
    private @Nullable CheckBox myGenerateAccessorsCheckBox;
    private @Nullable CheckBox myEscalateVisibilityCheckBox;
    private final List<Component> myNewClassComponents = new ArrayList<>();

    public IntroduceParameterObjectDialog(PsiMethod sourceMethod, Set<PsiParameter> selectedParameters) {
        super(sourceMethod);
        mySelectedParameters = selectedParameters;
    }

    @Override
    protected boolean isDelegateCheckboxVisible() {
        PsiClass containingClass = mySourceMethod.getContainingClass();
        return containingClass != null && !containingClass.isInterface();
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "RefactorJ.IntroduceParameterObject";
    }

    @Override
    public String getHelpId() {
        return HelpID.IntroduceParameterObject;
    }

    @Override
    protected String getSourceMethodPresentation() {
        return PsiFormatUtil.formatMethod(
            mySourceMethod,
            PsiSubstitutor.EMPTY,
            PsiFormatUtilBase.SHOW_CONTAINING_CLASS | PsiFormatUtilBase.SHOW_NAME,
            0
        );
    }

    @Override
    @RequiredReadAction
    protected UnifiedAbstractParameterTablePanel<VariableData> createParametersPanel() {
        PsiParameter[] parameters = mySourceMethod.getParameterList().getParameters();
        VariableData[] parameterInfo = new VariableData[parameters.length];
        for (int i = 0; i < parameterInfo.length; i++) {
            PsiParameter parameter = parameters[i];
            parameterInfo[i] = new VariableData(parameter);
            parameterInfo[i].name = parameter.getName();
            parameterInfo[i].passAsParameter = mySelectedParameters.isEmpty() || mySelectedParameters.contains(parameter);
        }
        return new UnifiedParameterTablePanel(myProject, parameterInfo) {
            @Override
            @RequiredUIAccess
            protected void updateSignature() {
                validateButtons();
            }
        };
    }

    @Override
    @RequiredUIAccess
    protected Component createParameterClassComponent(Disposable uiDisposable) {
        PsiFile file = mySourceMethod.getContainingFile();
        RadioGroup<Kind> group = RadioGroup.create();
        myKindGroup = group;

        TextBox classNameField = TextBox.create();
        classNameField.addValueListener(event -> validateButtons());
        myClassNameField = classNameField;
        EditorComboBox packageField = UnifiedPackageNameReferenceEditorCombo.create(
            file instanceof PsiJavaFile javaFile ? javaFile.getPackageName() : "",
            myProject,
            RECENTS_KEY
        );
        packageField.addValueListener(event -> validateButtons());
        myPackageField = packageField;

        FormBuilder newClassForm = FormBuilder.create()
            .addLabeled(JavaRefactoringLocalize.introduceParameterObjectNewClassName(), classNameField)
            .addLabeled(JavaRefactoringLocalize.introduceParameterObjectNewClassPackageName(), packageField);
        myNewClassComponents.add(classNameField);
        myNewClassComponents.add(packageField);
        if (ProjectRootManager.getInstance(myProject).getContentSourceRoots().length > 1) {
            UnifiedDestinationFolderComboBox destinationCb = new UnifiedDestinationFolderComboBox() {
                @Override
                public String getTargetPackage() {
                    return getPackageName();
                }
            };
            destinationCb.setData(myProject, file.getContainingDirectory(), packageField);
            myDestinationCb = destinationCb;
            newClassForm.addLabeled(RefactoringLocalize.targetDestinationFolder(), destinationCb.getComponent());
            myNewClassComponents.add(destinationCb.getComponent());
        }

        TextBox innerClassNameField = TextBox.create();
        innerClassNameField.addValueListener(event -> validateButtons());
        myInnerClassNameField = innerClassNameField;

        EditorComboBox existingClassField = UnifiedReferenceEditorCombo.create("", myProject, true, EXISTING_KEY);
        existingClassField.addValueListener(event -> {
            validateButtons();
            enableGenerateAccessors(uiDisposable);
        });
        myExistingClassField = existingClassField;
        CheckBox escalateVisibility = CheckBox.create(JavaRefactoringLocalize.introduceParameterObjectEscalateVisibilityOption(), true);
        myEscalateVisibilityCheckBox = escalateVisibility;
        CheckBox generateAccessors = CheckBox.create(JavaRefactoringLocalize.introduceParameterObjectGenerateAccessorsOption(), true);
        myGenerateAccessorsCheckBox = generateAccessors;

        RadioButton newClassButton = group.newButton(JavaRefactoringLocalize.introduceParameterObjectCreateNewClass(), Kind.NEW_CLASS);
        RadioButton innerClassButton = group.newButton(JavaRefactoringLocalize.introduceParameterObjectCreateInnerClass(), Kind.INNER_CLASS);
        RadioButton existingClassButton = group.newButton(JavaRefactoringLocalize.introduceParameterObjectUseExistingClass(), Kind.EXISTING_CLASS);
        PsiClass containingClass = mySourceMethod.getContainingClass();
        if (containingClass == null || containingClass.getQualifiedName() == null || containingClass.getContainingClass() != null) {
            innerClassButton.setEnabled(false);
        }
        group.setValue(Kind.NEW_CLASS);
        group.addValueListener(event -> {
            toggleRadioEnablement(uiDisposable);
            focusSelected();
        });

        VerticalLayout existingClassPanel = VerticalLayout.create();
        existingClassPanel.add(FormBuilder.create()
            .addLabeled(JavaRefactoringLocalize.introduceParameterObjectExistingClassName(), existingClassField)
            .build());
        existingClassPanel.add(escalateVisibility);
        existingClassPanel.add(generateAccessors);

        VerticalLayout layout = VerticalLayout.create();
        layout.add(newClassButton);
        layout.add(newClassForm.build());
        layout.add(innerClassButton);
        layout.add(FormBuilder.create().addLabeled(JavaRefactoringLocalize.introduceParameterObjectInnerClassName(), innerClassNameField).build());
        layout.add(existingClassButton);
        layout.add(existingClassPanel);

        toggleRadioEnablement(uiDisposable);
        return layout;
    }

    @RequiredUIAccess
    private void toggleRadioEnablement(Disposable uiDisposable) {
        Kind kind = getKind();
        for (Component component : myNewClassComponents) {
            component.setEnabled(kind == Kind.NEW_CLASS);
        }
        setEnabled(myInnerClassNameField, kind == Kind.INNER_CLASS);
        setEnabled(myExistingClassField, kind == Kind.EXISTING_CLASS);
        validateButtons();
        enableGenerateAccessors(uiDisposable);
    }

    @RequiredUIAccess
    private static void setEnabled(@Nullable Component component, boolean enabled) {
        if (component != null) {
            component.setEnabled(enabled);
        }
    }

    @RequiredUIAccess
    private void focusSelected() {
        Kind kind = getKind();
        Component focus = kind == Kind.EXISTING_CLASS ? myExistingClassField : kind == Kind.INNER_CLASS ? myInnerClassNameField : myClassNameField;
        if (focus instanceof HasFocus hasFocus) {
            hasFocus.focus();
        }
    }

    private Kind getKind() {
        RadioGroup<Kind> group = myKindGroup;
        Kind kind = group == null ? null : group.getValue();
        return kind == null ? Kind.NEW_CLASS : kind;
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myClassNameField;
    }

    @Override
    @RequiredReadAction
    protected JavaIntroduceParameterObjectClassDescriptor createClassDescriptor() {
        boolean useExistingClass = useExistingClass();
        boolean createInnerClass = getKind() == Kind.INNER_CLASS;
        String className;
        String packageName;
        if (createInnerClass) {
            className = getInnerClassName();
            packageName = "";
        }
        else if (useExistingClass) {
            String existingClassName = getExistingClassName();
            className = StringUtil.getShortName(existingClassName);
            packageName = StringUtil.getPackageName(existingClassName);
        }
        else {
            packageName = getPackageName();
            className = getClassName();
        }

        CheckBox escalateVisibility = myEscalateVisibilityCheckBox;
        String newVisibility = escalateVisibility != null && escalateVisibility.isEnabled() && escalateVisibility.getValueOrError()
            ? VisibilityUtil.ESCALATE_VISIBILITY
            : null;
        PackageWrapper targetPackage = new PackageWrapper(PsiManager.getInstance(myProject), packageName);
        UnifiedDestinationFolderComboBox destinationCb = myDestinationCb;
        MoveDestination moveDestination = destinationCb != null
            ? destinationCb.selectDirectory(targetPackage)
            : DestinationFolderComboBox.selectDirectory(null, targetPackage);
        PsiParameterList parameterList = mySourceMethod.getParameterList();
        List<ParameterInfoImpl> parameters = new ArrayList<>();
        UnifiedAbstractParameterTablePanel<VariableData> tablePanel = myParameterTablePanel;
        if (tablePanel != null) {
            for (VariableData data : tablePanel.getVariableData()) {
                if (data.passAsParameter) {
                    int oldParameterIndex = parameterList.getParameterIndex((PsiParameter) data.variable);
                    parameters.add(ParameterInfoImpl.create(oldParameterIndex).withName(data.name).withType(data.type));
                }
            }
        }
        ParameterInfoImpl[] infos = parameters.toArray(new ParameterInfoImpl[0]);
        CheckBox generateAccessors = myGenerateAccessorsCheckBox;
        return new JavaIntroduceParameterObjectClassDescriptor(
            className,
            packageName,
            moveDestination,
            useExistingClass,
            createInnerClass,
            newVisibility,
            infos,
            mySourceMethod,
            generateAccessors != null && generateAccessors.getValueOrError()
        );
    }

    @Override
    @RequiredReadAction
    protected void canRun() throws ConfigurationException {
        super.canRun();
        PsiNameHelper nameHelper = PsiNameHelper.getInstance(myProject);
        Kind kind = getKind();
        if (kind == Kind.INNER_CLASS) {
            String innerClassName = getInnerClassName();
            if (!nameHelper.isIdentifier(innerClassName)) {
                throw new ConfigurationException(JavaRefactoringLocalize.introduceParameterObjectErrorInvalidInnerClassName(innerClassName));
            }
            PsiClass containingClass = mySourceMethod.getContainingClass();
            if (containingClass != null && containingClass.findInnerClassByName(innerClassName, false) != null) {
                throw new ConfigurationException(JavaRefactoringLocalize.introduceParameterObjectErrorInnerClassAlreadyExist(innerClassName));
            }
        }
        else if (kind == Kind.NEW_CLASS) {
            String className = getClassName();
            if (className.isEmpty() || !nameHelper.isIdentifier(className)) {
                throw new ConfigurationException(JavaRefactoringLocalize.introduceParameterObjectErrorInvalidParameterClassName(className));
            }
            String packageName = getPackageName();
            if (packageName.isEmpty() || !nameHelper.isQualifiedName(packageName)) {
                throw new ConfigurationException(
                    JavaRefactoringLocalize.introduceParameterObjectErrorInvalidParameterClassPackageName(packageName)
                );
            }
        }
        else {
            String className = getExistingClassName();
            if (className.isEmpty() || !nameHelper.isQualifiedName(className)) {
                throw new ConfigurationException(
                    JavaRefactoringLocalize.introduceParameterObjectErrorInvalidQualifiedParameterClassName(className)
                );
            }
            if (JavaPsiFacade.getInstance(myProject).findClass(className, GlobalSearchScope.allScope(myProject)) == null) {
                throw new ConfigurationException(JavaRefactoringLocalize.introduceParameterObjectErrorClassDoesNotExist(className));
            }
        }
    }

    private String getInnerClassName() {
        return getText(myInnerClassNameField);
    }

    public String getPackageName() {
        return getText(myPackageField);
    }

    public String getExistingClassName() {
        return getText(myExistingClassField);
    }

    public String getClassName() {
        return getText(myClassNameField);
    }

    private static String getText(@Nullable ValueComponent<String> field) {
        String text = field == null ? null : field.getValue();
        return text == null ? "" : text.trim();
    }

    public boolean useExistingClass() {
        return getKind() == Kind.EXISTING_CLASS;
    }

    @RequiredUIAccess
    private void enableGenerateAccessors(Disposable uiDisposable) {
        CheckBox generateAccessors = myGenerateAccessorsCheckBox;
        CheckBox escalateVisibility = myEscalateVisibilityCheckBox;
        if (generateAccessors == null || escalateVisibility == null) {
            return;
        }
        if (!useExistingClass()) {
            generateAccessors.setEnabled(false);
            escalateVisibility.setEnabled(false);
            return;
        }
        String text = getExistingClassName();
        ReadAction.nonBlocking(() -> JavaPsiFacade.getInstance(myProject).findClass(text, GlobalSearchScope.allScope(myProject)))
            .coalesceBy(this)
            .expireWith(uiDisposable)
            .finishOnUiThread(Application::getDefaultModalityState, c -> {
                if (c != null) {
                    boolean isRecord = c.isRecord();
                    boolean existingIsLibraryClass = c.getContainingFile() instanceof PsiCompiledElement;
                    if (existingIsLibraryClass) {
                        generateAccessors.setValue(false);
                        escalateVisibility.setValue(false);
                    }
                    else if (isRecord) {
                        generateAccessors.setValue(false);
                    }
                    generateAccessors.setEnabled(!existingIsLibraryClass && !isRecord);
                    escalateVisibility.setEnabled(!existingIsLibraryClass);
                }
                else {
                    generateAccessors.setEnabled(false);
                    escalateVisibility.setEnabled(false);
                }
            })
            .submitDefault();
    }
}
