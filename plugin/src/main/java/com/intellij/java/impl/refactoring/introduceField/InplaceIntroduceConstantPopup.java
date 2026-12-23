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
package com.intellij.java.impl.refactoring.introduceField;

import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.impl.refactoring.ui.NameSuggestionsGenerator;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManagerImpl;
import com.intellij.java.impl.refactoring.util.occurrences.OccurrenceManager;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.java.localize.JavaRefactoringLocalize;
import consulo.language.editor.refactoring.action.RefactoringActionHandler;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.SuggestedNameInfo;
import consulo.language.psi.PsiElement;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * @author anna
 * @since 2011-03-18
 */
public class InplaceIntroduceConstantPopup extends AbstractInplaceIntroduceFieldPopup {
    private final @Nullable String myInitializerText;

    private CheckBox myReplaceAllCb;

    private CheckBox myMoveToAnotherClassCb;

    @RequiredReadAction
    @RequiredUIAccess
    public InplaceIntroduceConstantPopup(
        Project project,
        Editor editor,
        PsiClass parentClass,
        PsiExpression expr,
        PsiLocalVariable localVariable,
        PsiExpression[] occurrences,
        TypeSelectorManagerImpl typeSelectorManager,
        PsiElement anchorElement,
        PsiElement anchorElementIfAll, OccurrenceManager occurrenceManager
    ) {
        super(
            project,
            editor,
            expr,
            localVariable,
            occurrences,
            typeSelectorManager,
            IntroduceConstantHandlerImpl.REFACTORING_NAME.get(),
            parentClass,
            anchorElement,
            occurrenceManager,
            anchorElementIfAll
        );

        myInitializerText = getExprText(expr, localVariable);

        myWholePanel.add(getPreviewComponent());
        Component rightPanel = createRightPanel();
        // the only thing in it is hidden for a single occurrence, and the empty row would only be a gap
        if (myOccurrences.length > 1) {
            myWholePanel.add(rightPanel);
        }
        myWholePanel.add(createLeftPanel());
    }

    @RequiredReadAction
    private static @Nullable String getExprText(@Nullable PsiExpression expr, @Nullable PsiLocalVariable localVariable) {
        String exprText = expr != null ? expr.getText() : null;
        if (localVariable != null) {
            PsiExpression initializer = localVariable.getInitializer();
            return initializer != null ? initializer.getText() : exprText;
        }
        else {
            return exprText;
        }
    }

    @RequiredUIAccess
    private Component createRightPanel() {
        VerticalLayout right = VerticalLayout.create();
        CheckBox replaceAllCb = CheckBox.create(RefactoringLocalize.replaceAllOccurencesCheckbox());
        replaceAllCb.setFocusable(false);
        replaceAllCb.setVisible(myOccurrences.length > 1);
        myReplaceAllCb = replaceAllCb;
        right.add(replaceAllCb);

        return right;
    }

    @RequiredUIAccess
    private Component createLeftPanel() {
        VerticalLayout left = VerticalLayout.create();
        CheckBox moveToAnotherClassCb = CheckBox.create(
            JavaRefactoringLocalize.introduceConstantMoveToAnotherClassCheckbox(),
            JavaRefactoringSettings.getInstance().INTRODUCE_CONSTANT_MOVE_TO_ANOTHER_CLASS
        );
        moveToAnotherClassCb.setFocusable(false);
        myMoveToAnotherClassCb = moveToAnotherClassCb;
        left.add(moveToAnotherClassCb);
        return left;
    }

    private String getSelectedVisibility() {
        if (myParentClass != null && myParentClass.isInterface()) {
            return PsiModifier.PUBLIC;
        }
        String initialVisibility = JavaRefactoringSettings.getInstance().INTRODUCE_CONSTANT_VISIBILITY;
        if (initialVisibility == null) {
            initialVisibility = PsiModifier.PUBLIC;
        }
        return initialVisibility;
    }


    @Override
    @RequiredReadAction
    @RequiredUIAccess
    protected PsiVariable createFieldToStartTemplateOn(String[] names, PsiType psiType) {
        PsiElementFactory elementFactory = JavaPsiFacade.getElementFactory(myProject);
        return myProject.getApplication().runWriteAction((Supplier<PsiField>) () -> {
            PsiField field = elementFactory.createFieldFromText(
                psiType.getCanonicalText() + " " + chooseName(names, myParentClass.getLanguage()) + " = " + myInitializerText + ";",
                myParentClass
            );
            PsiUtil.setModifierProperty(field, PsiModifier.FINAL, true);
            PsiUtil.setModifierProperty(field, PsiModifier.STATIC, true);
            String visibility = getSelectedVisibility();
            if (visibility != null) {
                PsiUtil.setModifierProperty(field, visibility, true);
            }
            PsiElement anchorElementIfAll = getAnchorElementIfAll();
            PsiElement finalAnchorElement;
            for (finalAnchorElement = anchorElementIfAll;
                 finalAnchorElement != null && finalAnchorElement.getParent() != myParentClass;
                 finalAnchorElement = finalAnchorElement.getParent()) {
            }
            PsiMember anchorMember = finalAnchorElement instanceof PsiMember member ? member : null;
            field = BaseExpressionToFieldHandler.ConvertToFieldRunnable.appendField(
                myExpr,
                BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION,
                myParentClass,
                myParentClass,
                field,
                anchorMember
            );
            updateVariable(field);
            return field;
        });
    }

    @Override
    protected SuggestedNameInfo suggestNames(PsiType defaultType, @Nullable String propName) {
        PsiExpression expression = myExpr != null && myExpr.isValid() ? myExpr : null;
        JavaCodeStyleManager codeStyleManager = JavaCodeStyleManager.getInstance(myProject);
        NameSuggestionsGenerator generator =
            IntroduceConstantDialog.createNameSuggestionGenerator(propName, expression, codeStyleManager, null, myParentClass);
        return generator.getSuggestedNameInfo(defaultType);
    }

    @Override
    protected VariableKind getVariableKind() {
        return VariableKind.STATIC_FINAL_FIELD;
    }

    @Override
    public boolean isReplaceAllOccurrences() {
        return myReplaceAllCb.getValueOrError();
    }

    @Override
    @RequiredUIAccess
    public void setReplaceAllOccurrences(boolean allOccurrences) {
        myReplaceAllCb.setValue(allOccurrences);
    }

    @Override
    protected void saveSettings(PsiVariable psiVariable) {
        super.saveSettings(psiVariable);
        JavaRefactoringSettings.getInstance().INTRODUCE_CONSTANT_VISIBILITY = getSelectedVisibility();
    }

    @Override
    @RequiredUIAccess
    protected boolean performRefactoring() {
        JavaRefactoringSettings.getInstance().INTRODUCE_CONSTANT_MOVE_TO_ANOTHER_CLASS = myMoveToAnotherClassCb.getValueOrError();
        if (myMoveToAnotherClassCb.getValueOrError()) {
            myEditor.putUserData(INTRODUCE_RESTART, true);
            myProject.getApplication().invokeLater(() -> {
                myEditor.putUserData(ACTIVE_INTRODUCE, InplaceIntroduceConstantPopup.this);
                try {
                    IntroduceConstantHandlerImpl constantHandler = new IntroduceConstantHandlerImpl();
                    PsiLocalVariable localVariable = (PsiLocalVariable) getLocalVariable();
                    if (localVariable != null) {
                        constantHandler.invokeImpl(myProject, localVariable, myEditor);
                    }
                    else {
                        constantHandler.invokeImpl(myProject, myExpr, myEditor);
                    }
                }
                finally {
                    myEditor.putUserData(INTRODUCE_RESTART, false);
                    myEditor.putUserData(ACTIVE_INTRODUCE, null);
                    releaseResources();
                    if (myLocalMarker != null) {
                        myLocalMarker.dispose();
                    }
                    if (myExprMarker != null) {
                        myExprMarker.dispose();
                    }
                }
            });
            return false;
        }
        return super.performRefactoring();
    }

    @Override
    protected String getRefactoringId() {
        return "refactoring.extractConstant";
    }

    @Override
    protected boolean startsOnTheSameElement(RefactoringActionHandler handler, PsiElement element) {
        return handler instanceof IntroduceConstantHandlerImpl && super.startsOnTheSameElement(handler, element);
    }

    @Override
    @RequiredUIAccess
    protected void performIntroduce() {
        BaseExpressionToFieldHandler.Settings settings =
            new BaseExpressionToFieldHandler.Settings(getInputName(),
                getExpr(),
                getOccurrences(),
                isReplaceAllOccurrences(), true,
                true,
                BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION,
                getSelectedVisibility(), (PsiLocalVariable) getLocalVariable(),
                getType(),
                true,
                myParentClass, false, false
            );
        performIntroduce(settings);
    }

    @Override
    @RequiredUIAccess
    protected Component getComponent() {
        myReplaceAllCb.addValueListener(event -> restartInplaceIntroduceTemplate());

        return myWholePanel;
    }

    @Override
    protected String getActionName() {
        return "IntroduceConstant";
    }
}
