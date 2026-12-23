/*
 * Copyright 2000-2010 JetBrains s.r.o.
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
package com.intellij.java.impl.refactoring.extractSuperclass;

import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;
import consulo.ui.layout.DockLayout;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.Component;
import consulo.language.editor.ui.util.DocCommentPanel;
import com.intellij.java.impl.refactoring.ui.UnifiedMemberSelectionPanel;
import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.impl.refactoring.memberPullUp.PullUpProcessor;
import com.intellij.java.impl.refactoring.util.classMembers.InterfaceContainmentVerifier;
import com.intellij.java.impl.refactoring.util.classMembers.MemberInfo;
import com.intellij.java.impl.refactoring.util.classMembers.UsesAndInterfacesDependencyMemberInfoModel;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiMember;
import com.intellij.java.language.psi.PsiMethod;
import consulo.language.editor.refactoring.classMember.MemberInfoChange;
import consulo.language.editor.refactoring.classMember.MemberInfoModel;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.ui.util.DocCommentPolicy;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.collection.ArrayUtil;

import java.util.List;

class ExtractSuperclassDialog extends JavaExtractSuperBaseDialog {
  private final InterfaceContainmentVerifier myContainmentVerifier = new InterfaceContainmentVerifier() {
    public boolean checkedInterfacesContain(PsiMethod psiMethod) {
      return PullUpProcessor.checkedInterfacesContain(myMemberInfos, psiMethod);
    }
  };

  public interface Callback {
    @RequiredUIAccess
    CompletableFuture<Boolean> checkConflicts(ExtractSuperclassDialog dialog);
  }

  private final Callback myCallback;

  public ExtractSuperclassDialog(Project project, PsiClass sourceClass, List<MemberInfo> selectedMembers, Callback callback) {
    super(project, sourceClass, selectedMembers, ExtractSuperclassHandler.REFACTORING_NAME);
    myCallback = callback;
  }

  InterfaceContainmentVerifier getContainmentVerifier() {
    return myContainmentVerifier;
  }

  protected LocalizeValue getClassNameLabelText() {
    return isExtractSuperclass()
      ? RefactoringLocalize.superclassName()
      : RefactoringLocalize.extractsuperRenameOriginalClassTo();
  }

  @Override
  protected LocalizeValue getPackageNameLabelText() {
    return isExtractSuperclass()
      ? RefactoringLocalize.packageForNewSuperclass()
      : RefactoringLocalize.packageForOriginalClass();
  }

  protected String getEntityName() {
    return RefactoringLocalize.extractsuperclassSuperclass().get();
  }

  @Override
  protected LocalizeValue getTopLabelText() {
    return RefactoringLocalize.extractSuperclassFrom();
  }

  @Override
  @RequiredUIAccess
  protected Component createMembersComponent() {
    DockLayout panel = DockLayout.create();
    UnifiedMemberSelectionPanel memberSelectionPanel = new UnifiedMemberSelectionPanel(
      RefactoringLocalize.membersToFormSuperclass(),
      myMemberInfos,
      RefactoringLocalize.makeAbstract()
    );
    panel.center(memberSelectionPanel.getComponent());
    MemberInfoModel<PsiMember, MemberInfo> memberInfoModel =
      new UsesAndInterfacesDependencyMemberInfoModel(mySourceClass, null, false, myContainmentVerifier) {
        public Boolean isFixedAbstract(MemberInfo member) {
          return Boolean.TRUE;
        }
      };
    memberInfoModel.memberInfoChanged(new MemberInfoChange<PsiMember, MemberInfo>(myMemberInfos));
    memberSelectionPanel.getTable().setMemberInfoModel(memberInfoModel);
    memberSelectionPanel.getTable().addMemberInfoChangeListener(memberInfoModel);

    DocCommentPanel docCommentPanel = myDocCommentPanel;
    if (docCommentPanel != null) {
      panel.right(docCommentPanel.getComponent());
    }
    return panel;
  }

  @Override
  protected LocalizeValue getDocCommentPanelName() {
    return RefactoringLocalize.javadocForAbstracts();
  }

  @Override
  protected LocalizeValue getExtractedSuperNameNotSpecifiedMessage() {
    return RefactoringLocalize.noSuperclassNameSpecified();
  }

  @Override
  @RequiredUIAccess
  protected CompletableFuture<Boolean> checkConflicts() {
    return myCallback.checkConflicts(this);
  }

  @Override
  protected int getDocCommentPolicySetting() {
    return JavaRefactoringSettings.getInstance().EXTRACT_SUPERCLASS_JAVADOC;
  }

  @Override
  protected void setDocCommentPolicySetting(int policy) {
    JavaRefactoringSettings.getInstance().EXTRACT_SUPERCLASS_JAVADOC = policy;
  }


  @Override
  protected ExtractSuperBaseProcessor createProcessor() {
    return new ExtractSuperClassProcessor(myProject, getTargetDirectory(), getExtractedSuperName(),
                                          mySourceClass, ArrayUtil.toObjectArray(getSelectedMemberInfos(), MemberInfo.class), false,
                                          new DocCommentPolicy(getDocCommentPolicy()));
  }

  @Override
  public @Nullable String getHelpId() {
    return HelpID.EXTRACT_SUPERCLASS;
  }
}
