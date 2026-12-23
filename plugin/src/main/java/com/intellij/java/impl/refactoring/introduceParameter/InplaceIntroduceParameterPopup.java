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

import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.impl.refactoring.ui.TypeSelectorManagerImpl;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.codeEditor.markup.MarkupModel;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.colorScheme.EffectType;
import consulo.colorScheme.TextAttributes;
import consulo.content.scope.SearchScope;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.util.TextRange;
import consulo.java.localize.JavaLocalize;
import consulo.language.editor.refactoring.action.RefactoringActionHandler;
import consulo.language.editor.refactoring.introduce.inplace.OccurrencesChooser;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.SuggestedNameInfo;
import consulo.language.editor.refactoring.rename.inplace.SelectableInlayPresentation;
import consulo.language.editor.refactoring.rename.inplace.TemplateInlayUtil;
import consulo.language.editor.refactoring.rename.inplace.VirtualTemplateElement;
import consulo.language.editor.template.TemplateManager;
import consulo.language.editor.template.TemplateState;
import consulo.language.editor.inject.EditorWindow;
import consulo.language.psi.PsiElement;
import consulo.language.psi.scope.LocalSearchScope;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Hyperlink;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.Shortcut;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.style.StandardColors;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.primitive.ints.IntList;
import consulo.util.collection.primitive.ints.IntLists;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * User: anna
 * Date: 2/25/11
 */
public final class InplaceIntroduceParameterPopup extends AbstractJavaInplaceIntroducer {
    private final PsiMethod myMethod;
    private final PsiMethod myMethodToSearchFor;
    private final boolean myMustBeFinal;
    private OccurrencesChooser.ReplaceChoice myReplaceChoice;

    private int myParameterIndex = -1;
    private final InplaceIntroduceParameterUI myPanel;

    private @Nullable Disposable myEditorPreview;

    @RequiredUIAccess
    @RequiredReadAction
    InplaceIntroduceParameterPopup(
        Project project,
        Editor editor,
        TypeSelectorManagerImpl typeSelectorManager,
        @Nullable PsiExpression expr,
        @Nullable PsiLocalVariable localVar,
        PsiMethod method,
        PsiMethod methodToSearchFor,
        PsiExpression[] occurrences,
        IntList parametersToRemove,
        boolean mustBeFinal,
        OccurrencesChooser.ReplaceChoice replaceChoice
    ) {
        super(project, editor, expr, localVar, occurrences, typeSelectorManager, IntroduceParameterHandler.REFACTORING_NAME.get());
        myMethod = method;
        myMethodToSearchFor = methodToSearchFor;
        myMustBeFinal = mustBeFinal;
        myReplaceChoice = replaceChoice;

        myPanel = new InplaceIntroduceParameterUI(project, localVar, expr, method, parametersToRemove, typeSelectorManager, myOccurrences) {
            @Override
            protected @Nullable PsiParameter getParameter() {
                return InplaceIntroduceParameterPopup.this.getParameter();
            }

            @Override
            @RequiredUIAccess
            protected void updateControls(@Nullable CheckBox[] removeParamsCb) {
                super.updateControls(removeParamsCb);
                if (myParameterIndex < 0) {
                    return;
                }
                restartInplaceIntroduceTemplate();
            }

            @Override
            protected IntList getParametersToRemove() {
                IntList parameters = IntLists.newArrayList();
                CheckBox cbReplaceAllOccurences = myCbReplaceAllOccurences;
                if (cbReplaceAllOccurences == null || cbReplaceAllOccurences.getValueOrError()) {
                    for (int i = 0; i < myParametersToRemove.length; i++) {
                        if (myParametersToRemove[i] != null) {
                            parameters.add(i);
                        }
                    }
                }
                return parameters;
            }
        };
        myPanel.createDelegateCb(myWholePanel);
        myWholePanel.add(Hyperlink.create(
            RefactoringLocalize.inlayRenameLinkLabelMoreOptions(),
            event -> new IntroduceParameterHandler().invoke(myProject, myEditor, myMethod.getContainingFile(), myEditor.getDataContext())
        ));
    }

    @Override
    protected void showDialogAdvertisement(@Nullable String actionId) {
        Shortcut shortcut = KeymapUtil.getPrimaryShortcut(actionId);
        Shortcut selectDelegateShortcut = KeymapUtil.getPrimaryShortcut(VirtualTemplateElement.SELECT_ACTION_ID);
        if (shortcut != null && selectDelegateShortcut != null) {
            setAdvertisementText(JavaLocalize.introduceParameterAdvertisementText(
                KeymapUtil.getShortcutText(selectDelegateShortcut),
                KeymapUtil.getShortcutText(shortcut)
            ).get());
        }
        else {
            super.showDialogAdvertisement(actionId);
        }
    }

    @Override
    @RequiredUIAccess
    protected PsiVariable createFieldToStartTemplateOn(String[] names, PsiType defaultType) {
        PsiElementFactory elementFactory = JavaPsiFacade.getElementFactory(myMethod.getProject());
        return Application.get().runWriteAction((Supplier<PsiParameter>) () -> {
            PsiParameter anchor = JavaIntroduceParameterMethodUsagesProcessor.getAnchorParameter(myMethod);
            PsiParameter psiParameter = (PsiParameter) myMethod.getParameterList()
                .addAfter(elementFactory.createParameter(chooseName(names, myMethod.getLanguage()), defaultType), anchor);
            PsiUtil.setModifierProperty(psiParameter, PsiModifier.FINAL, myPanel.hasFinalModifier());
            myParameterIndex = myMethod.getParameterList().getParameterIndex(psiParameter);
            return psiParameter;
        });
    }

    @Override
    protected PsiElement checkLocalScope() {
        return myMethod;
    }

    @Override
    protected SearchScope getReferencesSearchScope(VirtualFile file) {
        return new LocalSearchScope(myMethod);
    }

    @Override
    protected VariableKind getVariableKind() {
        return VariableKind.PARAMETER;
    }

    @Override
    protected SuggestedNameInfo suggestNames(PsiType defaultType, @Nullable String propName) {
        return IntroduceParameterHandler.createNameSuggestionGenerator(myExpr, propName, myProject, null)
            .getSuggestedNameInfo(defaultType);
    }

    @RequiredReadAction
    private @Nullable PsiParameter getParameter() {
        if (!myMethod.isValid()) {
            return null;
        }
        PsiParameter[] parameters = myMethod.getParameterList().getParameters();
        return parameters.length > myParameterIndex && myParameterIndex >= 0 ? parameters[myParameterIndex] : null;
    }

    @Override
    protected @Nullable Component getComponent() {
        return null;
    }

    @Override
    @RequiredUIAccess
    protected void afterTemplateStart() {
        super.afterTemplateStart();
        TemplateState templateState =
            TemplateManager.getInstance(myProject).getTemplateState(EditorWindow.getTopLevelEditor(myEditor));
        if (templateState == null) {
            return;
        }

        TextRange currentVariableRange = templateState.getCurrentVariableRange();
        if (currentVariableRange == null) {
            return;
        }

        SelectableInlayPresentation presentation = IntroduceParameterHelper.createDelegatePresentation(
            templateState,
            JavaLocalize.introduceParameterInlayTitleDelegate(),
            isSelected -> {
                CheckBox cbGenerateDelegate = myPanel.myCbGenerateDelegate;
                if (cbGenerateDelegate != null) {
                    cbGenerateDelegate.setValue(isSelected);
                }
                updatePreview(templateState);
            }
        );
        TemplateInlayUtil.createNavigatableButton(templateState, currentVariableRange.getEndOffset(), presentation);

        updatePreview(templateState);
    }

    @Override
    @RequiredReadAction
    protected @Nullable String getExpressionText(@Nullable PsiExpression expr) {
        if (expr == null && myLocalVariable != null) {
            PsiExpression initializer = myLocalVariable.getInitializer();
            return initializer != null ? initializer.getText() : myLocalVariable.getName();
        }
        return super.getExpressionText(expr);
    }

    /**
     * Shows in the editor what happens to the signature of the method: the new parameter is marked as added and the
     * parameters which are no longer used are struck out, until the template ends or the preview is shown again.
     */
    @RequiredReadAction
    private void updatePreview(Disposable parentDisposable) {
        Disposable previousPreview = myEditorPreview;
        if (previousPreview != null) {
            Disposer.dispose(previousPreview);
        }
        Disposable preview = Disposable.newDisposable();
        Disposer.register(parentDisposable, preview);
        myEditorPreview = preview;

        PsiParameter psiParameter = getParameter();
        if (psiParameter == null) {
            return;
        }
        MarkupModel markupModel = myEditor.getMarkupModel();
        TextRange newParameterRange = psiParameter.getTextRange();
        List<RangeHighlighter> highlighters = new ArrayList<>();
        highlighters.add(markupModel.addRangeHighlighter(
            newParameterRange.getStartOffset(),
            newParameterRange.getEndOffset(),
            0,
            getTextAttributesForAdd(myEditor),
            HighlighterTargetArea.EXACT_RANGE
        ));
        PsiParameterList list = myMethod.getParameterList();
        for (PsiParameter parameter : list.getParameters()) {
            if (parameter != psiParameter && myPanel.isParamToRemove(parameter)) {
                TextRange range = parameter.getTextRange();
                highlighters.add(markupModel.addRangeHighlighter(
                    range.getStartOffset(),
                    range.getEndOffset(),
                    0,
                    getTestAttributesForRemoval(),
                    HighlighterTargetArea.EXACT_RANGE
                ));
            }
        }
        Disposer.register(preview, () -> {
            for (RangeHighlighter highlighter : highlighters) {
                highlighter.dispose();
            }
        });
    }

    @Override
    public boolean isReplaceAllOccurrences() {
        return myReplaceChoice.isAll();
    }

    @Override
    @RequiredReadAction
    protected @Nullable PsiVariable getVariable() {
        return getParameter();
    }

    @Override
    protected boolean startsOnTheSameElement(RefactoringActionHandler handler, PsiElement element) {
        return handler instanceof IntroduceParameterHandler && super.startsOnTheSameElement(handler, element);
    }

    @Override
    protected void saveSettings(PsiVariable psiVariable) {
        myPanel.saveSettings(JavaRefactoringSettings.getInstance());
    }

    @Override
    @RequiredUIAccess
    protected void performIntroduce() {
        boolean isDeleteLocalVariable = false;

        PsiExpression parameterInitializer = myExpr;
        if (getLocalVariable() != null) {
            if (myPanel.isUseInitializer()) {
                parameterInitializer = getLocalVariable().getInitializer();
            }
            isDeleteLocalVariable = myPanel.isDeleteLocalVariable();
        }

        IntList parametersToRemove = myPanel.getParametersToRemove();
        IntroduceParameterProcessor processor = new IntroduceParameterProcessor(
            myProject,
            myMethod,
            myMethodToSearchFor,
            parameterInitializer,
            myExpr,
            (PsiLocalVariable) getLocalVariable(),
            isDeleteLocalVariable,
            getInputName(),
            myReplaceChoice.isAll(),
            myPanel.getReplaceFieldsWithGetters(),
            myMustBeFinal || myPanel.isGenerateFinal(),
            isGenerateDelegate(),
            getType(),
            parametersToRemove
        );
        Runnable runnable = () -> {
            Runnable performRefactoring = () -> {
                processor.setPrepareSuccessfulSwingThreadCallback(() -> {
                });
                // the parameter is there once the refactoring is over
                processor.runAsync().thenAccept(changed -> {
                    normalizeParameterIdxAccordingToRemovedParams(parametersToRemove);
                    PsiParameter parameter = getParameter();
                    if (parameter != null) {
                        InplaceIntroduceParameterPopup.super.saveSettings(parameter);
                    }
                });
            };
            if (myProject.getApplication().isUnitTestMode()) {
                performRefactoring.run();
            }
            else {
                myProject.getApplication().invokeLater(performRefactoring);
            }
        };
        CommandProcessor.getInstance().executeCommand(myProject, runnable, getCommandName(), null);
    }

    public boolean isGenerateDelegate() {
        return myPanel.isGenerateDelegate();
    }

    public OccurrencesChooser.ReplaceChoice getReplaceChoice() {
        return myReplaceChoice;
    }

    private static TextAttributes getTextAttributesForAdd(Editor editor) {
        TextAttributes textAttributes = new TextAttributes();
        textAttributes.setBackgroundColor(editor.getColorsScheme().getColor(EditorColors.ADDED_LINES_COLOR));
        return textAttributes;
    }

    private static TextAttributes getTestAttributesForRemoval() {
        TextAttributes textAttributes = new TextAttributes();
        textAttributes.setEffectType(EffectType.STRIKEOUT);
        textAttributes.setEffectColor(StandardColors.BLACK);
        return textAttributes;
    }

    @Override
    protected String getActionName() {
        return "IntroduceParameter";
    }

    private void normalizeParameterIdxAccordingToRemovedParams(IntList parametersToRemove) {
        parametersToRemove.forEach(value -> {
            if (myParameterIndex >= value) {
                myParameterIndex--;
            }
        });
    }

    @Override
    public void setReplaceAllOccurrences(boolean replaceAll) {
        myReplaceChoice = replaceAll ? OccurrencesChooser.ReplaceChoice.ALL : OccurrencesChooser.ReplaceChoice.NO;
    }

    public PsiMethod getMethodToIntroduceParameter() {
        return myMethod;
    }

    public PsiMethod getMethodToSearchFor() {
        return myMethodToSearchFor;
    }
}
