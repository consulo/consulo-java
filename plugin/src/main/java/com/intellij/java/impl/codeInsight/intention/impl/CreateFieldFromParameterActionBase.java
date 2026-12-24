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
package com.intellij.java.impl.codeInsight.intention.impl;

import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.fileEditor.history.IdeDocumentHistory;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.intention.BaseIntentionAction;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.editor.refactoring.rename.SuggestedNameInfo;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public abstract class CreateFieldFromParameterActionBase extends BaseIntentionAction {
  private static final Logger LOG = Logger.getInstance(CreateFieldFromParameterActionBase.class);

  protected CreateFieldFromParameterActionBase() {
    setText(CodeInsightLocalize.intentionCreateFieldFromParameterFamily());
  }

  @Override
  public boolean isAvailable(Project project, Editor editor, PsiFile file) {
    PsiParameter parameter = FieldFromParameterUtils.findParameterAtCursor(file, editor);
    if (parameter == null || !isAvailable(parameter)) {
      return false;
    }
    setText(CodeInsightLocalize.intentionCreateFieldFromParameterText(parameter.getName()));

    return true;
  }

  protected abstract boolean isAvailable(PsiParameter parameter);


  @Override
  @RequiredUIAccess
  public void invoke(Project project, Editor editor, PsiFile file) {
    PsiParameter myParameter = FieldFromParameterUtils.findParameterAtCursor(file, editor);
    if (myParameter == null || !FileModificationService.getInstance().prepareFileForWrite(file)) return;

    IdeDocumentHistory.getInstance(project).includeCurrentPlaceAsChangePlace();
    try {
      processParameter(project, myParameter, !project.getApplication().isUnitTestMode());
    } catch (IncorrectOperationException e) {
      LOG.error(e);
    }
  }

  @RequiredUIAccess
  private void processParameter(
    Project project,
    PsiParameter myParameter,
    boolean isInteractive
  ) {
    PsiType type = getSubstitutedType(myParameter);
    JavaCodeStyleManager styleManager = JavaCodeStyleManager.getInstance(project);
    String parameterName = myParameter.getName();
    String propertyName = styleManager.variableNameToPropertyName(parameterName, VariableKind.PARAMETER);

    String fieldNameToCalc;
    boolean isFinalToCalc;
    PsiClass targetClass = PsiTreeUtil.getParentOfType(myParameter, PsiClass.class);
    PsiMethod method = (PsiMethod) myParameter.getDeclarationScope();

    boolean isMethodStatic = method.hasModifierProperty(PsiModifier.STATIC);

    VariableKind kind = isMethodStatic ? VariableKind.STATIC_FIELD : VariableKind.FIELD;
    SuggestedNameInfo suggestedNameInfo = styleManager.suggestVariableName(kind, propertyName, null, type);
    String[] names = suggestedNameInfo.names;

    if (isInteractive) {
      List<String> namesList = new ArrayList<>();
      ContainerUtil.addAll(namesList, names);
      String defaultName = styleManager.propertyNameToVariableName(propertyName, kind);
      if (namesList.contains(defaultName)) {
        Collections.swap(namesList, 0, namesList.indexOf(defaultName));
      } else {
        namesList.add(0, defaultName);
      }
      names = ArrayUtil.toStringArray(namesList);

      CreateFieldFromParameterDialog dialog =
        new CreateFieldFromParameterDialog(project, names, targetClass, method.isConstructor(), type);
      dialog.show();

      if (!dialog.isOK()) return;
      fieldNameToCalc = dialog.getEnteredName();
      isFinalToCalc = dialog.isDeclareFinal();

      suggestedNameInfo.nameChosen(fieldNameToCalc);
    } else {
      isFinalToCalc = !isMethodStatic && method.isConstructor();
      fieldNameToCalc = names[0];
    }

    boolean isFinal = isFinalToCalc;
    String fieldName = fieldNameToCalc;
    IntentionPreviewUtils.write(() -> {
      try {
        performRefactoring(project, targetClass, method, myParameter, type, fieldName, isMethodStatic, isFinal);
      } catch (IncorrectOperationException e) {
        LOG.error(e);
      }
    });
  }

  protected abstract PsiType getSubstitutedType(PsiParameter parameter);

  protected abstract void performRefactoring(
    Project project,
    PsiClass targetClass,
    PsiMethod method,
    PsiParameter myParameter,
    PsiType type,
    String fieldName,
    boolean methodStatic,
    boolean isFinal
  );

  @Override
  @RequiredReadAction
  public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile psiFile) {
    PsiParameter parameter = FieldFromParameterUtils.findParameterAtCursor(psiFile, editor);
    if (parameter == null) {
      return IntentionPreviewInfo.EMPTY;
    }
    processParameter(project, parameter, false);
    return IntentionPreviewInfo.DIFF;
  }

  @Override
  public boolean startInWriteAction() {
    return false;
  }
}
