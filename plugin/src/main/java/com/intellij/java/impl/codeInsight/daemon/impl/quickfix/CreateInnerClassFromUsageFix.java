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

import com.intellij.java.impl.refactoring.util.RefactoringUtil;
import com.intellij.java.language.impl.codeInsight.PsiClassListCellRenderer;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.ApplicationManager;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorPopupHelper;
import consulo.ide.impl.ui.impl.PopupChooserBuilder;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.editor.intention.SyntheticIntentionAction;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.ui.PsiElementListCellRenderer;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.ex.awt.JBList;
import consulo.ui.ex.popup.JBPopup;
import consulo.undoRedo.CommandProcessor;

import javax.swing.*;
import java.util.ArrayList;
import java.util.List;

import static com.intellij.java.impl.codeInsight.daemon.impl.quickfix.CreateClassKind.CLASS;
import static com.intellij.java.impl.codeInsight.daemon.impl.quickfix.CreateClassKind.INTERFACE;

/**
 * @author ven
 */
public class CreateInnerClassFromUsageFix extends CreateClassFromUsageBaseFix implements SyntheticIntentionAction {
  public CreateInnerClassFromUsageFix(PsiJavaCodeReferenceElement refElement, CreateClassKind kind) {
    super(kind, refElement);
  }

  @Override
  public LocalizeValue getText(String varName) {
    return JavaQuickFixLocalize.createInnerClassFromUsageText(myKind.getDescription().capitalize(), varName);
  }

  @Override
  public void invoke(Project project, Editor editor, PsiFile file) throws IncorrectOperationException {
    PsiJavaCodeReferenceElement element = getRefElement();
    assert element != null;
    String superClassName = getSuperClassName(element);
    PsiClass[] targets = getPossibleTargets(element);
    LOG.assertTrue(targets.length > 0);
    if (targets.length == 1) {
      doInvoke(targets[0], superClassName);
    }
    else {
      chooseTargetClass(targets, editor, superClassName);
    }
  }

  @Override
  public boolean isAvailable(Project project, Editor editor, PsiFile file) {
    return super.isAvailable(project, editor, file) && getPossibleTargets(getRefElement()).length > 0;
  }

  private static PsiClass[] getPossibleTargets(PsiJavaCodeReferenceElement element) {
    List<PsiClass> result = new ArrayList<PsiClass>();
    PsiElement run = element;
    PsiMember contextMember = PsiTreeUtil.getParentOfType(run, PsiMember.class);

    while (contextMember != null) {
      if (contextMember instanceof PsiClass && !(contextMember instanceof PsiTypeParameter)) {
        if (!isUsedInExtends(run, (PsiClass)contextMember)) {
          result.add((PsiClass)contextMember);
        }
      }
      run = contextMember;
      contextMember = PsiTreeUtil.getParentOfType(run, PsiMember.class);
    }

    return result.isEmpty() ? PsiClass.EMPTY_ARRAY : result.toArray(new PsiClass[result.size()]);
  }

  private static boolean isUsedInExtends(PsiElement element, PsiClass psiClass) {
    PsiReferenceList extendsList = psiClass.getExtendsList();
    PsiReferenceList implementsList = psiClass.getImplementsList();
    if (extendsList != null && PsiTreeUtil.isAncestor(extendsList, element, false)) {
      return true;
    }
      
    if (implementsList != null && PsiTreeUtil.isAncestor(implementsList, element, false)) {
      return true;
    }
    return false;
  }

  private void chooseTargetClass(PsiClass[] classes, Editor editor, final String superClassName) {
    final Project project = classes[0].getProject();

    final JList list = new JBList(classes);
    PsiElementListCellRenderer renderer = new PsiClassListCellRenderer();
    list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    list.setCellRenderer(renderer);
    PopupChooserBuilder builder = new PopupChooserBuilder(list);
    renderer.installSpeedSearch(builder);

    Runnable runnable = new Runnable() {
      @Override
      public void run() {
        int index = list.getSelectedIndex();
        if (index < 0) return;
        final PsiClass aClass = (PsiClass)list.getSelectedValue();
        CommandProcessor.getInstance().executeCommand(project, new Runnable() {
          @Override
          public void run() {
            ApplicationManager.getApplication().runWriteAction(new Runnable() {
              @Override
              public void run() {
                try {
                  doInvoke(aClass, superClassName);
                }
                catch (IncorrectOperationException e) {
                  LOG.error(e);
                }
              }
            });

          }
        }, getText().get(), null);
      }
    };

    JBPopup popup = builder.
        setTitle(JavaQuickFixLocalize.targetClassChooserTitle().get()).
        setItemChoosenCallback(runnable).
        createPopup();

    EditorPopupHelper.getInstance().showPopupInBestPositionFor(editor, popup);
  }

  private void doInvoke(PsiClass aClass, String superClassName) throws IncorrectOperationException {
    PsiJavaCodeReferenceElement ref = getRefElement();
    assert ref != null;
    doInvoke(aClass, superClassName, ref);
  }

  private void doInvoke(PsiClass aClass, String superClassName, PsiJavaCodeReferenceElement ref) throws IncorrectOperationException {
    String refName = ref.getReferenceName();
    LOG.assertTrue(refName != null);
    PsiElementFactory elementFactory = JavaPsiFacade.getInstance(aClass.getProject()).getElementFactory();
    PsiClass created = myKind == INTERFACE
                      ? elementFactory.createInterface(refName)
                      : myKind == CLASS ? elementFactory.createClass(refName) : elementFactory.createEnum(refName);
    PsiModifierList modifierList = created.getModifierList();
    LOG.assertTrue(modifierList != null);
    if (aClass.isInterface()) {
      modifierList.setModifierProperty(PsiModifier.PACKAGE_LOCAL, true);
    } else {
      modifierList.setModifierProperty(PsiModifier.PRIVATE, true);
    }
    if (RefactoringUtil.isInStaticContext(ref, aClass)) {
      modifierList.setModifierProperty(PsiModifier.STATIC, true);
    }
    if (superClassName != null) {
      PsiJavaCodeReferenceElement superClass =
        elementFactory.createReferenceElementByFQClassName(superClassName, created.getResolveScope());
      PsiReferenceList extendsList = created.getExtendsList();
      LOG.assertTrue(extendsList != null);
      extendsList.add(superClass);
    }
    CreateFromUsageBaseFix.setupGenericParameters(created, ref);

    created = (PsiClass)aClass.add(created);
    ref.bindToElement(created);
  }

  @Override
  @RequiredReadAction
  public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile psiFile) {
    PsiJavaCodeReferenceElement original = getRefElement();
    if (original == null || original.getContainingFile() != psiFile.getOriginalFile()) {
      return IntentionPreviewInfo.EMPTY;
    }
    PsiJavaCodeReferenceElement element = PsiTreeUtil.findSameElementInCopy(original, psiFile);
    PsiClass[] targets = getPossibleTargets(element);
    if (targets.length == 0) {
      return IntentionPreviewInfo.EMPTY;
    }
    doInvoke(targets[0], getSuperClassName(element), element);
    return IntentionPreviewInfo.DIFF;
  }
}
