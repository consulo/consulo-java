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
import com.intellij.java.impl.refactoring.ui.TypeSelectorManagerImpl;
import com.intellij.java.impl.refactoring.util.occurrences.OccurrenceManager;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import com.intellij.java.language.psi.util.PsiExpressionTrimRenderer;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.codeEditor.util.EditorUtil;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.editor.refactoring.action.RefactoringActionHandler;
import consulo.language.editor.refactoring.rename.SuggestedNameInfo;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.LightPopup;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * @author anna
 * @since 2011-03-15
 */
public class InplaceIntroduceFieldPopup extends AbstractInplaceIntroduceFieldPopup {

    private final boolean myStatic;

    private final IntroduceFieldPopupPanel myIntroduceFieldPanel;

    @RequiredUIAccess
    @RequiredReadAction
    public InplaceIntroduceFieldPopup(
        PsiLocalVariable localVariable,
        PsiClass parentClass,
        boolean aStatic,
        boolean currentMethodConstructor, PsiExpression[] occurrences,
        PsiExpression initializerExpression,
        TypeSelectorManagerImpl typeSelectorManager,
        Editor editor,
        boolean allowInitInMethod,
        boolean allowInitInMethodIfAll,
        PsiElement anchorElement,
        PsiElement anchorElementIfAll,
        OccurrenceManager occurrenceManager, Project project
    ) {
        super(
            project,
            editor,
            initializerExpression,
            localVariable,
            occurrences,
            typeSelectorManager,
            IntroduceFieldHandler.REFACTORING_NAME.get(),
            parentClass,
            anchorElement,
            occurrenceManager,
            anchorElementIfAll
        );
        myStatic = aStatic;
        myIntroduceFieldPanel = new IntroduceFieldPopupPanel(
            parentClass,
            initializerExpression,
            localVariable,
            currentMethodConstructor,
            localVariable != null,
            aStatic,
            myOccurrences,
            allowInitInMethod,
            allowInitInMethodIfAll,
            typeSelectorManager
        );

        myWholePanel.add(getPreviewComponent());
        myWholePanel.add(myIntroduceFieldPanel.createCenterPanel());

        myIntroduceFieldPanel.initializeControls(initializerExpression, IntroduceFieldDialog.ourLastInitializerPlace);
    }

    @Override
    @RequiredUIAccess
    protected void showBalloon() {
        super.showBalloon();
        LightPopup balloon = myBalloon;
        if (balloon != null) {
            // the place is looked up for as long as the popup is there, and no longer than the editor is
            Disposable selection = Disposable.newDisposable();
            balloon.addCloseListener(event -> Disposer.dispose(selection));
            EditorUtil.disposeWithEditor(myEditor, selection);
            myIntroduceFieldPanel.setupSelection(selection);
        }
    }

    @Override
    @RequiredUIAccess
    protected PsiField createFieldToStartTemplateOn(String[] names, PsiType defaultType) {
        PsiElementFactory elementFactory = JavaPsiFacade.getElementFactory(myProject);
        PsiField field = myProject.getApplication().runWriteAction(
            (Supplier<PsiField>) () -> DumbService.getInstance(myProject).computeWithAlternativeResolveEnabled(() -> {
                PsiField field1 = elementFactory.createField(chooseName(names, myParentClass.getLanguage()), defaultType);
                PsiUtil.setModifierProperty(field1, PsiModifier.FINAL, myIntroduceFieldPanel.isDeclareFinal());
                PsiUtil.setModifierProperty(field1, PsiModifier.STATIC, myStatic);
                String visibility = myIntroduceFieldPanel.getFieldVisibility();
                if (visibility != null) {
                    PsiUtil.setModifierProperty(field1, visibility, true);
                }
                field1 = (PsiField) myParentClass.add(field1);
                if (myExprText != null) {
                    updateInitializer(elementFactory, field1);
                }
                updateVariable(field1);
                return field1;
            })
        );
        PsiDocumentManager.getInstance(myProject).doPostponedOperationsAndUnblockDocument(myEditor.getDocument());
        return field;
    }

    @Override
    protected SuggestedNameInfo suggestNames(PsiType defaultType, @Nullable String propName) {
        PsiExpression expression = myExpr != null && myExpr.isValid() ? myExpr : null;
        PsiLocalVariable variable = (PsiLocalVariable) getLocalVariable();
        return suggestFieldName(defaultType, variable, expression, myStatic, myParentClass);
    }

    public static SuggestedNameInfo suggestFieldName(
        @Nullable PsiType defaultType,
        @Nullable PsiLocalVariable localVariable,
        PsiExpression initializer,
        boolean forStatic,
        PsiClass parentClass
    ) {
        return IntroduceFieldDialog.
            createGenerator(forStatic, localVariable, initializer, localVariable != null, null, parentClass, parentClass.getProject()).
            getSuggestedNameInfo(defaultType);
    }

    @Override
    protected VariableKind getVariableKind() {
        return VariableKind.FIELD;
    }

    @Override
    @RequiredUIAccess
    public void setReplaceAllOccurrences(boolean replaceAllOccurrences) {
        myIntroduceFieldPanel.setReplaceAllOccurrences(replaceAllOccurrences);
    }

    @Override
    @RequiredUIAccess
    protected void updateTitle(@Nullable PsiVariable variable, String value) {
        if (variable == null || !variable.hasInitializer()) {
            super.updateTitle(variable, value);
        }
        else {
            PsiExpression initializer = variable.getInitializer();
            assert initializer != null;
            String text = variable.getText().replace(variable.getName(), value);
            text = text.replace(initializer.getText(), PsiExpressionTrimRenderer.render(initializer));
            setPreviewText(text);
            revalidate();
        }
    }

    @Override
    @RequiredUIAccess
    protected void updateTitle(@Nullable PsiVariable variable) {
        if (variable != null) {
            updateTitle(variable, variable.getName());
        }
    }

    @Override
    protected String getRefactoringId() {
        return "refactoring.extractField";
    }

    @Override
    public boolean isReplaceAllOccurrences() {
        return myIntroduceFieldPanel.isReplaceAllOccurrences();
    }

    @Override
    protected void saveSettings(PsiVariable psiVariable) {
        super.saveSettings(psiVariable);
        JavaRefactoringSettings.getInstance().INTRODUCE_FIELD_VISIBILITY = myIntroduceFieldPanel.getFieldVisibility();
        myIntroduceFieldPanel.saveFinalState();
    }

    @Override
    protected boolean startsOnTheSameElement(RefactoringActionHandler handler, PsiElement element) {
        return handler instanceof IntroduceFieldHandler && super.startsOnTheSameElement(handler, element);
    }

    @Override
    protected Component getComponent() {
        myIntroduceFieldPanel.addOccurrenceListener(this::restartInplaceIntroduceTemplate);

        return myWholePanel;
    }

    private void updateInitializer(PsiElementFactory elementFactory, PsiField variable) {
        if (variable != null) {
            if (myIntroduceFieldPanel.getInitializerPlace() == BaseExpressionToFieldHandler.InitializationPlace.IN_FIELD_DECLARATION) {
                variable.setInitializer(elementFactory.createExpressionFromText(myExprText, variable));
            }
            else {
                variable.setInitializer(null);
            }
        }
    }

    @Override
    protected String getActionName() {
        return "IntroduceField";
    }

    public BaseExpressionToFieldHandler.@Nullable InitializationPlace getInitializerPlace() {
        return myIntroduceFieldPanel.getInitializerPlace();
    }

    @Override
    @RequiredUIAccess
    protected void performIntroduce() {
        IntroduceFieldDialog.ourLastInitializerPlace = myIntroduceFieldPanel.getInitializerPlace();
        BaseExpressionToFieldHandler.Settings settings =
            new BaseExpressionToFieldHandler.Settings(getInputName(),
                getExpr(),
                getOccurrences(),
                myIntroduceFieldPanel.isReplaceAllOccurrences(), myStatic,
                myIntroduceFieldPanel.isDeclareFinal(),
                myIntroduceFieldPanel.getInitializerPlace(),
                myIntroduceFieldPanel.getFieldVisibility(), (PsiLocalVariable) getLocalVariable(),
                getType(),
                myIntroduceFieldPanel.isDeleteVariable(),
                myParentClass, false, false
            );
        performIntroduce(settings);
    }
}
