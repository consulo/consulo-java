/*
 * Copyright 2000-2013 JetBrains s.r.o.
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

import com.intellij.java.analysis.codeInsight.intention.NamedQuickFix;
import com.intellij.java.language.impl.codeInsight.ExceptionUtil;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.WriteAction;
import consulo.java.analysis.impl.JavaQuickFixBundle;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.project.Project;
import consulo.ui.ex.awt.Messages;
import consulo.ui.ex.awt.UIUtil;
import org.jspecify.annotations.Nullable;

import java.util.*;

/**
 * @author mike
 */
public class AddExceptionToThrowsFix extends NamedQuickFix {
  private final PsiElement myWrongElement;

  public AddExceptionToThrowsFix(PsiElement wrongElement) {
    myWrongElement = wrongElement;
  }

  @Override
  @RequiredReadAction
  public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
    PsiFile psiFile = previewDescriptor.getFile();
    List<PsiClassType> exceptions = new ArrayList<>();
    PsiMethod targetMethod = collectExceptions(exceptions);
    if (targetMethod == null || targetMethod.getContainingFile() != psiFile.getOriginalFile()) {
      return IntentionPreviewInfo.EMPTY;
    }
    processMethod(project, PsiTreeUtil.findSameElementInCopy(targetMethod, psiFile), new LinkedHashSet<>(exceptions));
    return IntentionPreviewInfo.DIFF;
  }

  @Override
  public boolean startInWriteAction() {
    return false;
  }

  @Override
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    PsiFile file = descriptor.getFile();
    if (!FileModificationService.getInstance().prepareFileForWrite(file)) {
      return;
    }

    PsiDocumentManager.getInstance(project).commitAllDocuments();

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
List<PsiClassType> exceptions = new ArrayList<>();
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiMethod targetMethod = collectExceptions(exceptions);
    if (targetMethod == null) {
      return;
    }

    Set<PsiClassType> unhandledExceptions = new HashSet<>(exceptions);

    addExceptionsToThrowsList(project, targetMethod, unhandledExceptions);
  }

  static void addExceptionsToThrowsList( Project project,
                                        PsiMethod targetMethod,
                                        Set<PsiClassType> unhandledExceptions) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiMethod[] superMethods = getSuperMethods(targetMethod);

    boolean hasSuperMethodsWithoutExceptions = hasSuperMethodsWithoutExceptions(superMethods, unhandledExceptions);

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
boolean processSuperMethods;
    if (hasSuperMethodsWithoutExceptions && superMethods.length > 0) {
      int result = project.getApplication().isUnitTestMode() ? Messages.YES : Messages.showYesNoCancelDialog(
        JavaQuickFixBundle.message("add.exception.to.throws.inherited.method.warning.text", targetMethod.getName()),
        JavaQuickFixBundle.message("method.is.inherited.warning.title"),
        UIUtil.getQuestionIcon()
      );

      if (result == Messages.YES) {
        processSuperMethods = true;
      }
      else if (result == Messages.NO) {
        processSuperMethods = false;
      }
      else {
        return;
      }
    }
    else {
      processSuperMethods = false;
    }

    List<PsiElement> toModify = new ArrayList<>();
    toModify.add(targetMethod);
    if (processSuperMethods) {
      Collections.addAll(toModify, superMethods);
    }
    if (!FileModificationService.getInstance().preparePsiElementsForWrite(toModify)) {
      return;
    }
    WriteAction.run(() -> {
      processMethod(project, targetMethod, unhandledExceptions);

      if (processSuperMethods) {
        for (PsiMethod superMethod : superMethods) {
          processMethod(project, superMethod, unhandledExceptions);
        }
      }
    });
  }

  private static PsiMethod[] getSuperMethods(PsiMethod targetMethod) {
    List<PsiMethod> result = new ArrayList<>();
    collectSuperMethods(targetMethod, result);
    return result.toArray(new PsiMethod[result.size()]);
  }

  private static void collectSuperMethods(PsiMethod method, List<PsiMethod> result) {
    PsiMethod[] superMethods = method.findSuperMethods();
    for (PsiMethod superMethod : superMethods) {
      result.add(superMethod);
      collectSuperMethods(superMethod, result);
    }
  }

  private static boolean hasSuperMethodsWithoutExceptions(PsiMethod[] superMethods,
                                                          Set<PsiClassType> unhandledExceptions) {
    for (PsiMethod superMethod : superMethods) {
      PsiClassType[] referencedTypes = superMethod.getThrowsList().getReferencedTypes();

      Set<PsiClassType> exceptions = new HashSet<>(unhandledExceptions);
      for (PsiClassType referencedType : referencedTypes) {
        for (PsiClassType exception : unhandledExceptions) {
          if (referencedType.isAssignableFrom(exception)) {
            exceptions.remove(exception);
          }
        }
      }

      if (!exceptions.isEmpty()) {
        return true;
      }
    }

    return false;
  }

  private static void processMethod(Project project,
                                    PsiMethod targetMethod,
                                    Set<PsiClassType> unhandledExceptions) throws IncorrectOperationException {
    for (PsiClassType unhandledException : unhandledExceptions) {
      PsiClass exceptionClass = unhandledException.resolve();
      if (exceptionClass != null) {
        PsiUtil.addException(targetMethod, exceptionClass);
      }
    }

    CodeStyleManager.getInstance(project).reformat(targetMethod.getThrowsList());
  }

  @Override
  public boolean isAvailable(ProblemDescriptor descriptor) {
    PsiFile file = descriptor.getFile();
    if (!(file instanceof PsiJavaFile)) {
      return false;
    }
    if (!myWrongElement.isValid()) {
      return false;
    }

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
List<PsiClassType> unhandled = new ArrayList<>();
    if (collectExceptions(unhandled) == null) {
      return false;
    }

    setText(JavaQuickFixLocalize.addExceptionToThrowsText(unhandled.size()));
    return true;
  }

  @Nullable
  private PsiMethod collectExceptions(List<PsiClassType> unhandled) {
    PsiElement targetElement = null;
    PsiMethod targetMethod = null;

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiElement psiElement = myWrongElement instanceof PsiMethodReferenceExpression ? myWrongElement
      : PsiTreeUtil.getParentOfType(myWrongElement, PsiFunctionalExpression.class, PsiMethod.class);
    if (psiElement instanceof PsiFunctionalExpression) {
      targetMethod = LambdaUtil.getFunctionalInterfaceMethod(psiElement);
      targetElement = psiElement instanceof PsiLambdaExpression lambda ? lambda.getBody() : psiElement;
    }
    else if (psiElement instanceof PsiMethod method) {
      targetMethod = method;
      targetElement = psiElement;
    }

    if (targetElement == null || targetMethod == null || !targetMethod.getThrowsList().isPhysical()) {
      return null;
    }
    List<PsiClassType> exceptions = getUnhandledExceptions(myWrongElement, targetElement, targetMethod);
    if (exceptions == null || exceptions.isEmpty()) {
      return null;
    }
    unhandled.addAll(exceptions);
    return targetMethod;
  }

  @Nullable
  private static List<PsiClassType> getUnhandledExceptions(@Nullable PsiElement element, PsiElement topElement, PsiMethod targetMethod) {
    if (element == null || element == topElement && !(topElement instanceof PsiMethodReferenceExpression)) {
      return null;
    }
    List<PsiClassType> unhandledExceptions = ExceptionUtil.getUnhandledExceptions(element);
    if (!filterInProjectExceptions(targetMethod, unhandledExceptions).isEmpty()) {
      return unhandledExceptions;
    }
    if (topElement instanceof PsiMethodReferenceExpression) {
      return null;
    }
    return getUnhandledExceptions(element.getParent(), topElement, targetMethod);
  }

  private static Set<PsiClassType> filterInProjectExceptions(@Nullable PsiMethod targetMethod,
                                                             List<PsiClassType> unhandledExceptions) {
    if (targetMethod == null) {
      return Collections.emptySet();
    }

    Set<PsiClassType> result = new HashSet<>();

    if (targetMethod.getManager().isInProject(targetMethod)) {
      PsiMethod[] superMethods = targetMethod.findSuperMethods();
      for (PsiMethod superMethod : superMethods) {
        Set<PsiClassType> classTypes = filterInProjectExceptions(superMethod, unhandledExceptions);
        result.addAll(classTypes);
      }

      if (superMethods.length == 0) {
        result.addAll(unhandledExceptions);
      }
    }
    else {
      PsiClassType[] referencedTypes = targetMethod.getThrowsList().getReferencedTypes();
      for (PsiClassType referencedType : referencedTypes) {
        PsiClass psiClass = referencedType.resolve();
        if (psiClass == null) {
          continue;
        }
        for (PsiClassType exception : unhandledExceptions) {
          if (referencedType.isAssignableFrom(exception)) {
            result.add(exception);
          }
        }
      }
    }

    return result;
  }
}
