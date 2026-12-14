/*
 * Copyright 2006 Sascha Weinreuter
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.java.impl.intelliLang.util;

import consulo.navigation.NavigationRunner;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import com.intellij.java.language.psi.*;
import consulo.localize.LocalizeValue;
import consulo.navigation.NavigationItem;
import consulo.project.Project;
import consulo.util.lang.StringUtil;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import consulo.language.util.IncorrectOperationException;
import consulo.logging.Logger;

import org.jspecify.annotations.Nullable;

public class AnnotateFix implements LocalQuickFix {
  private final PsiModifierListOwner myElement;
  private final String myAnnotationName;
  private final String myArgList;

  public AnnotateFix(PsiModifierListOwner owner, String annotationClassname) {
    this(owner, annotationClassname, null);
  }

  public AnnotateFix(PsiModifierListOwner owner, String annotationClassname, @Nullable String argList) {
    myElement = owner;
    myAnnotationName = annotationClassname;
    myArgList = argList;
  }

  public LocalizeValue getName() {
    return LocalizeValue.localizeTODO("Annotate with @" + StringUtil.getShortName(myAnnotationName));
  }

  public boolean canApply() {
    return PsiUtilEx.isInSourceContent(myElement) && myElement.getModifierList() != null;
  }

  public void applyFix(Project project, ProblemDescriptor descriptor) {
    if (!FileModificationService.getInstance().preparePsiElementForWrite(myElement)) {
      return;
    }
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiElementFactory factory = JavaPsiFacade.getInstance(project).getElementFactory();
    try {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiClass psiClass = JavaPsiFacade.getInstance(project).findClass(myAnnotationName, myElement.getResolveScope());
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
InitializerRequirement requirement = InitializerRequirement.calcInitializerRequirement(psiClass);

      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String argList;
      if (myArgList == null) {
        switch (requirement) {
          case VALUE_REQUIRED:
          case OTHER_REQUIRED:
            argList = "(\"\")";
            break;
          default:
            argList = "";
        }
      }
      else {
        argList = myArgList;
      }

      PsiAnnotation annotation = factory.createAnnotationFromText("@" + myAnnotationName + argList, myElement);
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiModifierList modifierList = myElement.getModifierList();

      if (modifierList != null) {
        annotation = (PsiAnnotation)modifierList.addBefore(annotation, modifierList.getFirstChild());
        annotation = (PsiAnnotation)JavaCodeStyleManager.getInstance(project).shortenClassReferences(annotation);

        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiAnnotationParameterList list = annotation.getParameterList();
        if (requirement != InitializerRequirement.NONE_REQUIRED && myArgList == null) {
          NavigationRunner.navigate(project, (NavigationItem)list, true);
        }
      }
    }
    catch (IncorrectOperationException e) {
      Logger.getInstance(getClass().getName()).error(e);
    }
  }
}
