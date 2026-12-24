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
package com.intellij.java.impl.codeInsight.daemon.impl.quickfix;

import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.CommonClassNames;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiElementFactory;
import com.intellij.java.language.psi.PsiJavaCodeReferenceElement;
import com.intellij.java.language.psi.PsiReferenceList;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.history.IdeDocumentHistory;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.intention.SyntheticIntentionAction;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.navigation.OpenFileDescriptor;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * @author Mike
 */
public class CreateClassFromUsageFix extends CreateClassFromUsageBaseFix implements SyntheticIntentionAction {
  public CreateClassFromUsageFix(PsiJavaCodeReferenceElement refElement, CreateClassKind kind) {
    super(kind, refElement);
  }

  @Override
  public LocalizeValue getText(String varName) {
    return JavaQuickFixLocalize.createClassFromUsageText(myKind.getDescription().capitalize(), varName);
  }

  @RequiredUIAccess
  @Override
  public void invoke(Project project, Editor editor, PsiFile file) {
    PsiJavaCodeReferenceElement element = getRefElement();
    assert element != null;
    if (!FileModificationService.getInstance().preparePsiElementForWrite(element)) return;
    String superClassName = getSuperClassName(element);
    PsiClass aClass = CreateFromUsageUtils.createClass(element, myKind, superClassName);
    if (aClass == null) return;

    project.getApplication().runWriteAction(() -> {
      PsiJavaCodeReferenceElement refElement = element;
      try {
        refElement = (PsiJavaCodeReferenceElement)refElement.bindToElement(aClass);
      }
      catch (IncorrectOperationException e) {
        LOG.error(e);
      }

      IdeDocumentHistory.getInstance(project).includeCurrentPlaceAsChangePlace();

      OpenFileDescriptor descriptor = OpenFileDescriptorFactory.getInstance(refElement.getProject())
          .builder(aClass.getContainingFile().getVirtualFile())
          .offset(aClass.getTextOffset())
          .build();
      FileEditorManager.getInstance(aClass.getProject()).openTextEditorAsync(descriptor, true);
    });
  }

  @Override
  @RequiredReadAction
  public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile psiFile) {
    PsiJavaCodeReferenceElement element = getRefElement();
    String name = element == null ? null : element.getReferenceName();
    if (name == null) {
      return IntentionPreviewInfo.EMPTY;
    }
    PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
    PsiClass aClass = switch (myKind) {
      case INTERFACE -> factory.createInterface(name);
      case ENUM -> factory.createEnum(name);
      case ANNOTATION -> factory.createAnnotationType(name);
      case CLASS -> factory.createClass(name);
      default -> null;
    };
    if (aClass == null) {
      return IntentionPreviewInfo.EMPTY;
    }
    String superClassName = getSuperClassName(element);
    if (superClassName != null && (myKind != CreateClassKind.ENUM || !superClassName.equals(CommonClassNames.JAVA_LANG_ENUM))) {
      GlobalSearchScope resolveScope = element.getResolveScope();
      PsiClass superClass = JavaPsiFacade.getInstance(project).findClass(superClassName, resolveScope);
      PsiReferenceList superList = myKind == CreateClassKind.INTERFACE || superClass == null || !superClass.isInterface()
        ? aClass.getExtendsList() : aClass.getImplementsList();
      if (superList != null) {
        PsiElement reference = superList.add(factory.createReferenceElementByFQClassName(superClassName, resolveScope));
        JavaCodeStyleManager.getInstance(project).shortenClassReferences(reference);
      }
    }
    CreateFromUsageBaseFix.setupGenericParameters(aClass, element);
    CodeStyleManager.getInstance(project).reformat(aClass);
    return new IntentionPreviewInfo.CustomDiff(JavaFileType.INSTANCE, "", aClass.getText());
  }

  @Override
  public boolean startInWriteAction() {
    return false;
  }
}
