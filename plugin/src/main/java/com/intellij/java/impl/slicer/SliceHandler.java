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
package com.intellij.java.impl.slicer;

import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiLiteralExpression;
import com.intellij.java.language.psi.PsiVariable;
import consulo.application.ReadAction;
import consulo.codeEditor.Editor;
import consulo.language.editor.TargetElementUtil;
import consulo.language.editor.action.CodeInsightActionHandler;
import consulo.language.editor.hint.HintManager;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.scope.dialog.ModelScopeItem;
import consulo.language.editor.ui.scope.AnalysisUIOptions;
import consulo.language.editor.ui.scope.BaseAnalysisActionDialog;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * @author cdr
 */
public class SliceHandler implements CodeInsightActionHandler {
  protected static final LocalizeValue SCOPE_TITLE = LocalizeValue.localizeTODO("Analyze scope");

  private record DialogData(AnalysisScope scope, List<ModelScopeItem> items) {
  }

  private final boolean myDataFlowToThis;

  public SliceHandler(boolean dataFlowToThis) {
    myDataFlowToThis = dataFlowToThis;
  }

  @Override
  public void invoke(Project project, Editor editor, PsiFile file) {
    PsiDocumentManager.getInstance(project).commitAllDocuments(); // prevents problems with smart pointers creation
    PsiElement expression = getExpressionAtCaret(editor, file);
    if (expression == null) {
      HintManager.getInstance()
                 .showErrorHint(editor,
                                "Cannot find what to analyze. Please stand on the expression or variable or method parameter and try again.");
      return;
    }

    SliceManager sliceManager = SliceManager.getInstance(project);
    sliceManager.slice(expression, myDataFlowToThis, this);
  }

  @Override
  public boolean startInWriteAction() {
    return false;
  }

  @Nullable
  public PsiElement getExpressionAtCaret(Editor editor, PsiFile file) {
    int offset = TargetElementUtil.adjustOffset(file, editor.getDocument(), editor.getCaretModel().getOffset());
    if (offset == 0) {
      return null;
    }
    PsiElement atCaret = file.findElementAt(offset);

    PsiElement element = PsiTreeUtil.getParentOfType(atCaret, PsiExpression.class, PsiVariable.class);
    if (myDataFlowToThis && element instanceof PsiLiteralExpression) return null;
    return element;
  }

  /**
   * @param consumer gets the parameters on the UI thread, it is not called if the user cancels
   */
  public void askForParams(PsiElement element,
                           boolean dataFlowToThis,
                           SliceManager.StoredSettingsBean storedSettingsBean,
                           LocalizeValue dialogTitle,
                           @RequiredUIAccess Consumer<SliceAnalysisParams> consumer) {
    Project project = element.getProject();

    ReadAction.nonBlocking(() -> {
        AnalysisScope scope = new AnalysisScope(element.getContainingFile());
        return new DialogData(scope, BaseAnalysisActionDialog.standardItems(project, scope, element.getModule(), element));
      })
      .expireWith(project)
      .expireWhen(() -> !element.isValid())
      .submitDefault()
      .onSuccess(data -> project.getUIAccess().give(() -> {
        AnalysisUIOptions analysisUIOptions = new AnalysisUIOptions();
        analysisUIOptions.save(storedSettingsBean.analysisUIOptions);

        SliceAnalysisParams params = new SliceAnalysisParams();
        params.dataFlowToThis = dataFlowToThis;

        BaseAnalysisActionDialog dialog = createDialog(project, dialogTitle, data.items(), analysisUIOptions, storedSettingsBean, params);
        dialog.showAsync(data.scope(), scope -> {
          storedSettingsBean.analysisUIOptions.save(analysisUIOptions);

          params.scope = scope;
          consumer.accept(params);
        });
      }));
  }

  /**
   * @param params the dialog puts its own settings there when it is confirmed
   */
  @RequiredUIAccess
  protected BaseAnalysisActionDialog createDialog(Project project,
                                                  LocalizeValue dialogTitle,
                                                  List<ModelScopeItem> items,
                                                  AnalysisUIOptions analysisUIOptions,
                                                  SliceManager.StoredSettingsBean storedSettingsBean,
                                                  SliceAnalysisParams params) {
    return new BaseAnalysisActionDialog(dialogTitle, SCOPE_TITLE, project, items, analysisUIOptions, true);
  }
}
