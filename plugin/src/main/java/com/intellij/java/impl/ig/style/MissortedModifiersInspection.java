/*
 * Copyright 2003-2007 Dave Griffith, Bas Leijdekkers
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
package com.intellij.java.impl.ig.style;

import com.intellij.java.impl.refactoring.util.ModifierListUtil;
import com.intellij.java.language.psi.*;
import com.siyeh.ig.BaseInspection;
import com.siyeh.ig.BaseInspectionVisitor;
import com.siyeh.ig.InspectionGadgetsFix;
import com.siyeh.ig.psiutils.CommentTracker;
import com.siyeh.localize.InspectionGadgetsLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.deadCodeNotWorking.impl.SingleCheckboxOptionsPanel;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

import javax.swing.*;

@ExtensionImpl
public class MissortedModifiersInspection extends BaseInspection {

  /**
   * @noinspection PublicField
   */
  public boolean m_requireAnnotationsFirst = true;

  public LocalizeValue getDisplayName() {
    return InspectionGadgetsLocalize.missortedModifiersDisplayName();
  }

  protected String buildErrorString(Object... infos) {
    return InspectionGadgetsLocalize.missortedModifiersProblemDescriptor().get();
  }

  public BaseInspectionVisitor buildVisitor() {
    return new MissortedModifiersVisitor();
  }

  public InspectionGadgetsFix buildFix(Object... infos) {
    return new SortModifiersFix();
  }

  public JComponent createOptionsPanel() {
    LocalizeValue message = InspectionGadgetsLocalize.missortedModifiersRequireOption();
    return new SingleCheckboxOptionsPanel(message.get(), this, "m_requireAnnotationsFirst");
  }

  private static class SortModifiersFix extends InspectionGadgetsFix {

    public LocalizeValue getName() {
      return InspectionGadgetsLocalize.missortedModifiersSortQuickfix();
    }

    public void doFix(Project project, ProblemDescriptor descriptor)
      throws IncorrectOperationException {

      PsiModifierList modifierList = (PsiModifierList)descriptor.getPsiElement();
      PsiModifierList newModifierList = ModifierListUtil.createSortedModifierList(modifierList, true, false);
      if (newModifierList != null) {
        new CommentTracker().replaceAndRestoreComments(modifierList, newModifierList);
      }
    }
  }

  private class MissortedModifiersVisitor extends BaseInspectionVisitor {

    @Override
    public void visitClass(PsiClass aClass) {
      super.visitClass(aClass);
      checkForMissortedModifiers(aClass);
    }

    @Override
    public void visitClassInitializer(
      PsiClassInitializer initializer) {
      super.visitClassInitializer(initializer);
      checkForMissortedModifiers(initializer);
    }

    @Override
    public void visitLocalVariable(PsiLocalVariable variable) {
      super.visitLocalVariable(variable);
      checkForMissortedModifiers(variable);
    }

    @Override
    public void visitParameter(PsiParameter parameter) {
      super.visitParameter(parameter);
      checkForMissortedModifiers(parameter);
    }

    @Override
    public void visitMethod(PsiMethod method) {
      super.visitMethod(method);
      checkForMissortedModifiers(method);
    }

    @Override
    public void visitField(PsiField field) {
      super.visitField(field);
      checkForMissortedModifiers(field);
    }

    private void checkForMissortedModifiers(
      PsiModifierListOwner listOwner) {
      PsiModifierList modifierList = listOwner.getModifierList();
      if (modifierList == null) {
        return;
      }
      if (!isModifierListMissorted(modifierList)) {
        return;
      }
      registerError(modifierList);
    }

    private boolean isModifierListMissorted(PsiModifierList modifierList) {
      if (modifierList == null) {
        return false;
      }
      PsiElement[] children = modifierList.getChildren();
      String currentModifier = null;
      boolean afterTypeAnnotation = false;
      for (PsiElement child : children) {
        if (child instanceof PsiJavaToken) {
          String text = child.getText();
          if (afterTypeAnnotation || currentModifier != null && ModifierListUtil.MODIFIER_COMPARATOR.compare(text, currentModifier) < 0) {
            return true;
          }
          currentModifier = text;
        }
        if (child instanceof PsiAnnotation annotation && m_requireAnnotationsFirst && currentModifier != null) {
          if (!ModifierListUtil.isOfType(annotation, modifierList)) {
            //things aren't in order, since annotations come first
            return true;
          }
          // the ones of the type stand next to it
          afterTypeAnnotation = true;
        }
      }
      return false;
    }
  }
}
