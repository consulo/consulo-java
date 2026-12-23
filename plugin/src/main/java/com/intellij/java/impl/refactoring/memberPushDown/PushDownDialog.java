/*
 * Copyright 2000-2026 JetBrains s.r.o.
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
package com.intellij.java.impl.refactoring.memberPushDown;

import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.impl.refactoring.ui.UnifiedMemberSelectionTable;
import com.intellij.java.impl.refactoring.util.classMembers.MemberInfo;
import com.intellij.java.impl.refactoring.util.classMembers.UsesDependencyMemberInfoModel;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiMember;
import consulo.language.editor.refactoring.classMember.ANDCombinedMemberInfoModel;
import consulo.language.editor.refactoring.classMember.DelegatingMemberInfoModel;
import consulo.language.editor.refactoring.classMember.MemberInfoModel;
import consulo.language.editor.refactoring.classMember.UsedByDependencyMemberInfoModel;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.memberPushDown.AbstractPushDownDialog;
import consulo.language.editor.refactoring.ui.UnifiedAbstractMemberSelectionTable;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;

import java.util.List;

public class PushDownDialog extends AbstractPushDownDialog<MemberInfo, PsiMember, PsiClass> {
    public PushDownDialog(Project project, MemberInfo[] memberInfos, PsiClass aClass) {
        super(project, memberInfos, aClass);
    }

    @Override
    protected MemberInfoModel<PsiMember, MemberInfo> createMemberInfoModel() {
        return new MyMemberInfoModel();
    }

    @Override
    @RequiredUIAccess
    protected UnifiedAbstractMemberSelectionTable<PsiMember, MemberInfo> createMemberSelectionTable(List<MemberInfo> infos) {
        return new UnifiedMemberSelectionTable(infos, RefactoringLocalize.keepAbstractColumnHeader());
    }

    @Override
    protected int getDocCommentPolicy() {
        return JavaRefactoringSettings.getInstance().PULL_UP_MEMBERS_JAVADOC;
    }

    @Override
    public String getHelpId() {
        return HelpID.MEMBERS_PUSH_DOWN;
    }

    private class MyMemberInfoModel extends DelegatingMemberInfoModel<PsiMember, MemberInfo> {
        MyMemberInfoModel() {
            super(new ANDCombinedMemberInfoModel<>(
                new UsesDependencyMemberInfoModel<>(getSourceClass(), null, false),
                new UsedByDependencyMemberInfoModel<>(getSourceClass())
            ));
        }
    }
}
