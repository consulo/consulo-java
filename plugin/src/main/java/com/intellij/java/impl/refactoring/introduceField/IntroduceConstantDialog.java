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
package com.intellij.java.impl.refactoring.introduceField;

import com.intellij.java.impl.codeInsight.completion.JavaCompletionUtil;
import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.impl.refactoring.introduceParameter.AbstractJavaInplaceIntroducer;
import com.intellij.java.impl.refactoring.ui.JavaVisibilityPanel;
import com.intellij.java.impl.refactoring.ui.NameSuggestionsGenerator;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManagerImpl;
import com.intellij.java.impl.refactoring.ui.UnifiedNameSuggestionsManager;
import com.intellij.java.impl.refactoring.ui.UnifiedReferenceEditorCombo;
import com.intellij.java.impl.refactoring.util.EnumConstantsUtil;
import com.intellij.java.impl.refactoring.util.RefactoringMessageUtil;
import com.intellij.java.language.codeInsight.AnnotationUtil;
import com.intellij.java.language.impl.psi.impl.source.resolve.JavaResolveUtil;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.component.PropertiesComponent;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.SuggestedNameInfo;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.ui.EditorComboBox;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.ProjectPropertiesComponent;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.RecentsManager;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.usage.UsageViewUtil;
import consulo.util.collection.ArrayUtil;
import consulo.util.lang.Comparing;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

class IntroduceConstantDialog extends RefactoringDialogDescriptor {
    private static final Logger LOG = Logger.getInstance(IntroduceConstantDialog.class);
    private static final String RECENTS_KEY = "IntroduceConstantDialog.RECENTS_KEY";
    protected static final String NONNLS_SELECTED_PROPERTY = "INTRODUCE_CONSTANT_NONNLS";

    private final PsiClass myParentClass;
    private final @Nullable PsiExpression myInitializerExpression;
    private final @Nullable PsiLocalVariable myLocalVariable;
    private final boolean myInvokedOnDeclaration;
    private final PsiExpression[] myOccurrences;
    private final @Nullable String myEnteredName;
    private final int myOccurrencesCount;
    private @Nullable PsiClass myTargetClass;
    private final TypeSelectorManagerImpl myTypeSelectorManager;
    private final JavaCodeStyleManager myCodeStyleManager;
    private boolean myReplaceAllOccurrences;

    private @Nullable UnifiedNameSuggestionsManager myNameSuggestionsManager;
    private @Nullable CheckBox myCbReplaceAll;
    private @Nullable CheckBox myCbDeleteVariable;
    private boolean myCbDeleteVariableState;
    private @Nullable EditorComboBox myTfTargetClassName;
    private BaseExpressionToFieldHandler.@Nullable TargetDestination myDestinationClass;
    private @Nullable CheckBox myCbNonNls;
    private @Nullable JavaVisibilityPanel myVPanel;
    private @Nullable CheckBox myIntroduceEnumConstantCb;
    private boolean myOK;

    IntroduceConstantDialog(
        Project project,
        PsiClass parentClass,
        @Nullable PsiExpression initializerExpression,
        @Nullable PsiLocalVariable localVariable,
        boolean isInvokedOnDeclaration,
        PsiExpression[] occurrences,
        @Nullable PsiClass targetClass,
        TypeSelectorManagerImpl typeSelectorManager,
        @Nullable String enteredName
    ) {
        super(project, RefactoringLocalize.introduceConstantTitle());
        myParentClass = parentClass;
        myInitializerExpression = initializerExpression;
        myLocalVariable = localVariable;
        myInvokedOnDeclaration = isInvokedOnDeclaration;
        myOccurrences = occurrences;
        myEnteredName = enteredName;
        myOccurrencesCount = occurrences.length;
        myTargetClass = targetClass;
        myTypeSelectorManager = typeSelectorManager;
        myCodeStyleManager = JavaCodeStyleManager.getInstance(project);
    }

    /**
     * @return whether the user pressed OK
     */
    @RequiredUIAccess
    public CompletableFuture<Boolean> showAndGetAsync() {
        return showAsync().handle((value, error) -> error == null && value != null && myOK);
    }

    @Override
    protected boolean hasPreviewButton() {
        return false;
    }

    @Override
    public String getHelpId() {
        return HelpID.INTRODUCE_CONSTANT;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#com.intellij.refactoring.introduceField.IntroduceConstantDialog";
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

    private String getTargetClassName() {
        EditorComboBox targetClassName = myTfTargetClassName;
        String text = targetClassName == null ? null : targetClassName.getValue();
        return text == null ? "" : text.trim();
    }

    public BaseExpressionToFieldHandler.@Nullable TargetDestination getDestinationClass() {
        return myDestinationClass;
    }

    public boolean introduceEnumConstant() {
        CheckBox enumConstant = myIntroduceEnumConstantCb;
        return enumConstant != null && enumConstant.isEnabled() && enumConstant.getValueOrError();
    }

    public String getFieldVisibility() {
        JavaVisibilityPanel vPanel = myVPanel;
        String visibility = vPanel == null ? null : vPanel.getVisibility();
        return visibility == null ? PsiModifier.PUBLIC : visibility;
    }

    public boolean isReplaceAllOccurrences() {
        CheckBox replaceAll = myCbReplaceAll;
        return myOccurrencesCount > 1 && replaceAll != null && replaceAll.getValueOrError();
    }

    public @Nullable PsiType getSelectedType() {
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        return manager == null ? myTypeSelectorManager.getDefaultType() : manager.getSelectedType();
    }

    public boolean isDeleteVariable() {
        CheckBox deleteVariable = myCbDeleteVariable;
        return myInvokedOnDeclaration || deleteVariable != null && deleteVariable.getValueOrError();
    }

    public boolean isAnnotateAsNonNls() {
        CheckBox nonNls = myCbNonNls;
        return nonNls != null && nonNls.isVisible() && nonNls.getValueOrError();
    }

    public void setReplaceAllOccurrences(boolean replaceAllOccurrences) {
        myReplaceAllOccurrences = replaceAllOccurrences;
        CheckBox replaceAll = myCbReplaceAll;
        if (replaceAll != null) {
            replaceAll.setValue(replaceAllOccurrences);
        }
    }

    @Override
    @RequiredUIAccess
    @RequiredReadAction
    protected Component createContentComponent(Disposable uiDisposable) {
        String propertyName = myLocalVariable != null
            ? myCodeStyleManager.variableNameToPropertyName(myLocalVariable.getName(), VariableKind.LOCAL_VARIABLE)
            : null;
        UnifiedNameSuggestionsManager manager = new UnifiedNameSuggestionsManager(
            myProject,
            myTypeSelectorManager,
            createNameSuggestionGenerator(propertyName, myInitializerExpression, myCodeStyleManager, myEnteredName, myParentClass)
        );
        myNameSuggestionsManager = manager;
        manager.getNameField().addValueListener(event -> validateButtons());

        Set<String> possibleClassNames = new LinkedHashSet<>();
        for (PsiExpression occurrence : myOccurrences) {
            PsiClass parentClass = new IntroduceConstantHandlerImpl().getParentClass(occurrence);
            if (parentClass != null && parentClass.getQualifiedName() != null) {
                possibleClassNames.add(parentClass.getQualifiedName());
            }
        }
        EditorComboBox targetClassName = UnifiedReferenceEditorCombo.create("", myProject, true, RECENTS_KEY);
        List<String> items = new ArrayList<>(possibleClassNames);
        Collections.reverse(items);
        for (String recent : targetClassName.getItems()) {
            if (!items.contains(recent)) {
                items.add(recent);
            }
        }
        targetClassName.setItems(items);
        if (!possibleClassNames.isEmpty()) {
            targetClassName.setValue(items.get(0));
        }
        myTfTargetClassName = targetClassName;

        CheckBox enumConstant = CheckBox.create(RefactoringLocalize.introduceConstantEnumCb(), true);
        myIntroduceEnumConstantCb = enumConstant;

        CheckBox replaceAll = CheckBox.create(RefactoringLocalize.replaceAllOccurences(myOccurrencesCount), myReplaceAllOccurrences);
        myCbReplaceAll = replaceAll;
        replaceAll.setVisible(myOccurrencesCount > 1);

        CheckBox deleteVariable = CheckBox.create(RefactoringLocalize.deleteVariableDeclaration());
        myCbDeleteVariable = deleteVariable;
        if (myLocalVariable != null) {
            if (myInvokedOnDeclaration) {
                deleteVariable.setEnabled(false);
                deleteVariable.setValue(true);
            }
            else {
                deleteVariable.addValueListener(event -> {
                    if (deleteVariable.isEnabled()) {
                        myCbDeleteVariableState = deleteVariable.getValueOrError();
                    }
                });
                updateCbDeleteVariable();
            }
        }
        else {
            deleteVariable.setVisible(false);
        }

        CheckBox nonNls = CheckBox.create(RefactoringLocalize.annotateFieldAsNonnlsCheckbox());
        myCbNonNls = nonNls;
        if ((myTypeSelectorManager.isSuggestedType(CommonClassNames.JAVA_LANG_STRING)
            || myLocalVariable != null && AnnotationUtil.isAnnotated(myLocalVariable, AnnotationUtil.NON_NLS, false, false))
            && PsiUtil.isLanguageLevel5OrHigher(myParentClass)
            && JavaPsiFacade.getInstance(myProject).findClass(AnnotationUtil.NON_NLS, myParentClass.getResolveScope()) != null) {
            PropertiesComponent component = ProjectPropertiesComponent.getInstance(myProject);
            nonNls.setValue(component.isTrueValue(NONNLS_SELECTED_PROPERTY));
            nonNls.addValueListener(event -> component.setValue(NONNLS_SELECTED_PROPERTY, Boolean.toString(nonNls.getValueOrError())));
        }
        else {
            nonNls.setVisible(false);
        }

        JavaVisibilityPanel vPanel = new JavaVisibilityPanel(false, true);
        myVPanel = vPanel;
        vPanel.setVisibility(JavaRefactoringSettings.getInstance().INTRODUCE_CONSTANT_VISIBILITY);

        replaceAll.addValueListener(event -> {
            updateTypeSelector();
            updateCbDeleteVariable();
        });
        targetClassName.addValueListener(event -> {
            targetClassChanged();
            enableEnumDependant(introduceEnumConstant());
        });
        enumConstant.addValueListener(event -> enableEnumDependant(introduceEnumConstant()));

        updateTypeSelector();
        enumConstant.setEnabled(isSuitableForEnumConstant());
        updateVisibilityPanel();
        enableEnumDependant(introduceEnumConstant());

        DockLayout enumRow = DockLayout.create();
        enumRow.right(enumConstant);

        VerticalLayout options = VerticalLayout.create();
        options.add(replaceAll);
        options.add(deleteVariable);
        options.add(nonNls);

        VerticalLayout layout = VerticalLayout.create(Space.SMALL);
        layout.add(FormBuilder.create()
            .addLabeled(RefactoringLocalize.introduceConstantFieldOfType(), manager.getTypeField())
            .addLabeled(RefactoringLocalize.namePrompt(), manager.getNameField())
            .build());
        Label targetClassLabel = Label.create(RefactoringLocalize.introduceConstantIntroduceToClass());
        targetClassLabel.setTarget(targetClassName);
        layout.add(targetClassLabel);
        layout.add(targetClassName);
        layout.add(enumRow);
        layout.add(options);
        layout.add(vPanel.getComponent());
        return layout;
    }

    protected static NameSuggestionsGenerator createNameSuggestionGenerator(
        String propertyName,
        PsiExpression psiExpression,
        JavaCodeStyleManager codeStyleManager,
        String enteredName, PsiClass parentClass
    ) {
        return type -> {
            SuggestedNameInfo nameInfo =
                codeStyleManager.suggestVariableName(VariableKind.STATIC_FINAL_FIELD, propertyName, psiExpression, type);
            if (psiExpression != null) {
                String[] names = nameInfo.names;
                for (int i = 0, namesLength = names.length; i < namesLength; i++) {
                    String name = names[i];
                    if (parentClass.findFieldByName(name, false) != null) {
                        names[i] = codeStyleManager.suggestUniqueVariableName(name, psiExpression, true);
                    }
                }
            }
            String[] strings = AbstractJavaInplaceIntroducer.appendUnresolvedExprName(
                JavaCompletionUtil.completeVariableNameForRefactoring(codeStyleManager, type, VariableKind.LOCAL_VARIABLE, nameInfo),
                psiExpression
            );
            return new SuggestedNameInfo.Delegate(
                enteredName != null ? ArrayUtil.mergeArrays(new String[]{enteredName}, strings) : strings,
                nameInfo
            );
        };
    }

    @RequiredUIAccess
    private void targetClassChanged() {
        myTargetClass = JavaPsiFacade.getInstance(myProject).findClass(getTargetClassName(), GlobalSearchScope.projectScope(myProject));
        updateVisibilityPanel();
        CheckBox enumConstant = myIntroduceEnumConstantCb;
        if (enumConstant != null) {
            enumConstant.setEnabled(isSuitableForEnumConstant());
        }
    }

    private boolean isSuitableForEnumConstant() {
        return EnumConstantsUtil.isSuitableForEnumConstant(getSelectedType(), myTargetClass)
            && PsiTreeUtil.getParentOfType(myInitializerExpression, PsiEnumConstant.class) == null;
    }

    @RequiredUIAccess
    private void enableEnumDependant(boolean enable) {
        JavaVisibilityPanel vPanel = myVPanel;
        if (vPanel != null) {
            if (enable) {
                vPanel.disableAllButPublic();
            }
            else {
                updateVisibilityPanel();
            }
        }
        CheckBox nonNls = myCbNonNls;
        if (nonNls != null) {
            nonNls.setEnabled(!enable);
        }
    }

    @RequiredUIAccess
    private void updateCbDeleteVariable() {
        CheckBox deleteVariable = myCbDeleteVariable;
        if (deleteVariable == null || myLocalVariable == null || myInvokedOnDeclaration) {
            return;
        }
        if (!isReplaceAllOccurrences()) {
            deleteVariable.setEnabled(false);
            deleteVariable.setValue(false, false);
        }
        else {
            deleteVariable.setEnabled(true);
            deleteVariable.setValue(myCbDeleteVariableState, false);
        }
    }

    @RequiredUIAccess
    private void updateTypeSelector() {
        myTypeSelectorManager.setAllOccurrences(isReplaceAllOccurrences());
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        if (manager != null) {
            manager.updateTypes();
        }
    }

    @RequiredUIAccess
    private void updateVisibilityPanel() {
        JavaVisibilityPanel vPanel = myVPanel;
        if (vPanel == null) {
            return;
        }
        PsiClass targetClass = myTargetClass;
        if (targetClass != null && targetClass.isInterface()) {
            vPanel.disableAllButPublic();
            return;
        }
        vPanel.enableAll();
        // exclude all modifiers not visible from all occurences
        Set<String> visible = new HashSet<>();
        visible.add(PsiModifier.PRIVATE);
        visible.add(PsiModifier.PROTECTED);
        visible.add(PsiModifier.PACKAGE_LOCAL);
        visible.add(PsiModifier.PUBLIC);
        for (PsiExpression occurrence : myOccurrences) {
            for (Iterator<String> iterator = visible.iterator(); iterator.hasNext(); ) {
                String modifier = iterator.next();
                try {
                    String modifierText = PsiModifier.PACKAGE_LOCAL.equals(modifier) ? "" : modifier + " ";
                    PsiField field = JavaPsiFacade.getInstance(myProject)
                        .getElementFactory()
                        .createFieldFromText(modifierText + "int xxx;", targetClass);
                    if (!JavaResolveUtil.isAccessible(field, targetClass, field.getModifierList(), occurrence, targetClass, null)) {
                        iterator.remove();
                    }
                }
                catch (IncorrectOperationException e) {
                    LOG.error(e);
                }
            }
        }
        if (!visible.contains(getFieldVisibility())) {
            if (visible.contains(PsiModifier.PUBLIC)) {
                vPanel.setVisibility(PsiModifier.PUBLIC);
            }
            if (visible.contains(PsiModifier.PACKAGE_LOCAL)) {
                vPanel.setVisibility(PsiModifier.PACKAGE_LOCAL);
            }
            if (visible.contains(PsiModifier.PROTECTED)) {
                vPanel.setVisibility(PsiModifier.PROTECTED);
            }
            if (visible.contains(PsiModifier.PRIVATE)) {
                vPanel.setVisibility(PsiModifier.PRIVATE);
            }
        }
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
        String targetClassName = getTargetClassName();
        UIAccess uiAccess = UIAccess.current();
        if (!"".equals(targetClassName) && !Comparing.strEqual(targetClassName, myParentClass.getQualifiedName())) {
            PsiClass newClass = JavaPsiFacade.getInstance(myProject).findClass(targetClassName, GlobalSearchScope.projectScope(myProject));
            if (newClass == null) {
                MessageBoxes.okCancel()
                    .asError()
                    .title(IntroduceConstantHandlerImpl.REFACTORING_NAME)
                    .text(RefactoringLocalize.classDoesNotExistInTheProject())
                    .showAsync(myProject)
                    .whenCompleteAsync((ok, error) -> {
                        if (Boolean.TRUE.equals(ok)) {
                            BaseExpressionToFieldHandler.TargetDestination destination =
                                new BaseExpressionToFieldHandler.TargetDestination(targetClassName, myParentClass);
                            destination.chooseDirectoryAsync().whenCompleteAsync((directory, chooseError) -> {
                                myDestinationClass = destination;
                                checkFieldAndFinish(null, targetClassName, uiAccess);
                            }, uiAccess);
                        }
                    }, uiAccess);
                return;
            }
            myDestinationClass = new BaseExpressionToFieldHandler.TargetDestination(newClass);
            checkFieldAndFinish(newClass, targetClassName, uiAccess);
            return;
        }
        checkFieldAndFinish(myParentClass, targetClassName, uiAccess);
    }

    @RequiredUIAccess
    private void checkFieldAndFinish(@Nullable PsiClass newClass, String targetClassName, UIAccess uiAccess) {
        String fieldName = getEnteredName();
        if (newClass != null && !myParentClass.getLanguage().equals(newClass.getLanguage())) {
            setErrorText(RefactoringLocalize.moveToDifferentLanguage(
                UsageViewUtil.getType(myParentClass),
                myParentClass.getQualifiedName(),
                newClass.getQualifiedName()
            ));
            return;
        }
        PsiField oldField = newClass == null ? null : newClass.findFieldByName(fieldName, true);
        if (oldField == null) {
            finishOK(targetClassName);
            return;
        }
        PsiClass containingClass = oldField.getContainingClass();
        MessageBoxes.yesNo()
            .asWarning()
            .title(IntroduceFieldHandler.REFACTORING_NAME)
            .text(RefactoringLocalize.fieldExists(fieldName, containingClass == null ? "" : containingClass.getQualifiedName()))
            .showAsync(myProject)
            .whenCompleteAsync((yes, error) -> {
                if (Boolean.TRUE.equals(yes)) {
                    finishOK(targetClassName);
                }
            }, uiAccess);
    }

    @RequiredUIAccess
    private void finishOK(String targetClassName) {
        JavaRefactoringSettings.getInstance().INTRODUCE_CONSTANT_VISIBILITY = getFieldVisibility();
        RecentsManager.getInstance(myProject).registerRecentEntry(RECENTS_KEY, targetClassName);
        UnifiedNameSuggestionsManager manager = myNameSuggestionsManager;
        if (manager != null) {
            manager.nameSelected();
        }
        myOK = true;
        closeOKAction();
    }
}
