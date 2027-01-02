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
package com.intellij.java.impl.codeInsight.daemon.impl.quickfix;

import com.intellij.java.impl.codeInsight.generation.PsiMethodMember;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiTypesUtil;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.codeEditor.ScrollType;
import consulo.document.util.TextRange;
import consulo.ide.impl.idea.ide.util.MemberChooser;
import consulo.java.analysis.impl.JavaQuickFixBundle;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.CodeInsightUtilCore;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiReference;
import consulo.language.psi.scope.LocalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class InitializeFinalFieldInConstructorFix implements LocalQuickFix {
  private final PsiField myField;

  public InitializeFinalFieldInConstructorFix(PsiField field) {
    myField = field;
  }

  @Override
  public LocalizeValue getName() {
    return JavaQuickFixLocalize.initializeFinalFieldInConstructorName();
  }

  @Override
  @RequiredReadAction
  public boolean isAvailable(ProblemDescriptor descriptor) {
    if (!myField.isValid() || myField.hasModifierProperty(PsiModifier.STATIC) || myField.hasInitializer()) {
      return false;
    }

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiClass containingClass = myField.getContainingClass();
    if (containingClass == null || containingClass.getName() == null) {
      return false;
    }

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiManager manager = myField.getManager();
    return manager != null && manager.isInProject(myField);
  }

  @Override
  @RequiredUIAccess
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    Editor editor = descriptor.getEditor();
    PsiFile file = descriptor.getFile();
    if (!FileModificationService.getInstance().prepareFileForWrite(file)) return;

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiClass myClass = myField.getContainingClass();
    if (myClass == null) {
      return;
    }
    if (myClass.getConstructors().length == 0) {
      createDefaultConstructor(myClass, project, editor, file);
    }

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
List<PsiMethod> constructors = choose(filterIfFieldAlreadyAssigned(myField, myClass.getConstructors()), project);

    project.getApplication().runWriteAction(() -> {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
List<PsiExpressionStatement> statements = addFieldInitialization(constructors, myField, project);
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpressionStatement highestStatement = getHighestElement(statements);
      if (highestStatement == null) return;

      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiAssignmentExpression expression = (PsiAssignmentExpression)highestStatement.getExpression();
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiElement rightExpression = expression.getRExpression();

      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
TextRange expressionRange = rightExpression.getTextRange();
      editor.getCaretModel().moveToOffset(expressionRange.getStartOffset());
      editor.getScrollingModel().scrollToCaret(ScrollType.RELATIVE);
      editor.getSelectionModel().setSelection(expressionRange.getStartOffset(), expressionRange.getEndOffset());
    });
  }

  @Nullable
  @RequiredReadAction
  private static <T extends PsiElement> T getHighestElement(List<T> elements) {
    T highest = null;
    int highestTextOffset = Integer.MAX_VALUE;
    for (T element : elements) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
T forcedElem = CodeInsightUtilCore.forcePsiPostprocessAndRestoreElement(element);
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
int startOffset = forcedElem.getTextOffset();
      if (startOffset < highestTextOffset) {
        highest = forcedElem;
        highestTextOffset = startOffset;
      }
    }
    return highest;
  }

  private static List<PsiExpressionStatement> addFieldInitialization(
    List<PsiMethod> constructors,
    PsiField field,
    Project project
  ) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
List<PsiExpressionStatement> statements = new ArrayList<>();
    for (PsiMethod constructor : constructors) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiExpressionStatement statement = addFieldInitialization(constructor, field, project);
      if (statement != null) {
        statements.add(statement);
      }
    }
    return statements;
  }

  @Nullable
  private static PsiExpressionStatement addFieldInitialization(
    PsiMethod constructor,
    PsiField field,
    Project project
  ) {
    PsiCodeBlock methodBody = constructor.getBody();
    if (methodBody == null) return null;

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String fieldName = field.getName();
    String stmtText = fieldName + " = " + suggestInitValue(field) + ";";
    if (methodContainsParameterWithName(constructor, fieldName)) {
      stmtText = "this." + stmtText;
    }

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiManager psiManager = PsiManager.getInstance(project);
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiElementFactory factory = JavaPsiFacade.getInstance(psiManager.getProject()).getElementFactory();
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
CodeStyleManager codeStyleManager = CodeStyleManager.getInstance(project);

    return (PsiExpressionStatement)methodBody.add(codeStyleManager.reformat(factory.createStatementFromText(stmtText, methodBody)));
  }

  private static boolean methodContainsParameterWithName(PsiMethod constructor, String name) {
    for (PsiParameter parameter : constructor.getParameterList().getParameters()) {
      if (name.equals(parameter.getName())) {
        return true;
      }
    }
    return false;
  }

  private static List<PsiMethod> choose(PsiMethod[] ctors, Project project) {
    if (project.getApplication().isUnitTestMode()) {
      return Arrays.asList(ctors);
    }

    if (ctors.length == 1) {
      return Arrays.asList(ctors[0]);
    }

    if (ctors.length > 1) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
MemberChooser<PsiMethodMember> chooser = new MemberChooser<>(toPsiMethodMemberArray(ctors), false, true, project);
      chooser.setTitle(JavaQuickFixBundle.message("initialize.final.field.in.constructor.choose.dialog.title"));
      chooser.show();

      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
List<PsiMethodMember> chosenMembers = chooser.getSelectedElements();
      if (chosenMembers != null) {
        return Arrays.asList(toPsiMethodArray(chosenMembers));
      }
    }

    return Collections.emptyList();
  }

  private static PsiMethodMember[] toPsiMethodMemberArray(PsiMethod[] methods) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiMethodMember[] result = new PsiMethodMember[methods.length];
    for (int i = 0; i < methods.length; i++) {
      result[i] = new PsiMethodMember(methods[i]);
    }
    return result;
  }

  private static PsiMethod[] toPsiMethodArray(List<PsiMethodMember> methodMembers) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiMethod[] result = new PsiMethod[methodMembers.size()];
    int i = 0;
    for (PsiMethodMember methodMember : methodMembers) {
      result[i++] = methodMember.getElement();
    }
    return result;
  }

  @RequiredUIAccess
  private static void createDefaultConstructor(PsiClass psiClass, Project project, Editor editor, PsiFile file) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
AddDefaultConstructorFix defaultConstructorFix = new AddDefaultConstructorFix(psiClass);
    project.getApplication().runWriteAction(() -> defaultConstructorFix.applyFix());
  }

  @RequiredReadAction
  private static PsiMethod[] filterIfFieldAlreadyAssigned(PsiField field, PsiMethod[] ctors) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
List<PsiMethod> result = new ArrayList<>(Arrays.asList(ctors));
    for (PsiReference reference : ReferencesSearch.search(field, new LocalSearchScope(ctors))) {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiElement element = reference.getElement();
      if (element instanceof PsiReferenceExpression referenceExpression && PsiUtil.isOnAssignmentLeftHand(referenceExpression)) {
        result.remove(PsiTreeUtil.getParentOfType(element, PsiMethod.class));
      }
    }
    return result.toArray(new PsiMethod[result.size()]);
  }

  private static String suggestInitValue(PsiField field) {
    PsiType type = field.getType();
    return PsiTypesUtil.getDefaultValueOfType(type);
  }

  @Override
  @RequiredReadAction
  public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
    PsiFile psiFile = previewDescriptor.getFile();
    if (myField.getContainingFile() != psiFile.getOriginalFile()) {
      return IntentionPreviewInfo.EMPTY;
    }
    PsiField field = PsiTreeUtil.findSameElementInCopy(myField, psiFile);
    PsiClass containingClass = field.getContainingClass();
    if (containingClass == null) {
      return IntentionPreviewInfo.EMPTY;
    }
    if (containingClass.getConstructors().length == 0) {
      new AddDefaultConstructorFix(containingClass).applyFix();
    }
    addFieldInitialization(Arrays.asList(filterIfFieldAlreadyAssigned(field, containingClass.getConstructors())), field, project);
    return IntentionPreviewInfo.DIFF;
  }

  @Override
  public boolean startInWriteAction() {
    return false;
  }
}
