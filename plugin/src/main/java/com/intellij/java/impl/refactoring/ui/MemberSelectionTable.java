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

/*
 * Created by IntelliJ IDEA.
 * User: dsl
 * Date: 17.06.2002
 * Time: 16:35:43
 * To change template for new class use
 * Code Style | Class Templates options (Tools | IDE Options).
 */
package com.intellij.java.impl.refactoring.ui;

import com.intellij.java.impl.refactoring.util.classMembers.MemberInfo;
import com.intellij.java.language.psi.PsiMember;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiModifier;
import consulo.application.AllIcons;
import consulo.language.editor.refactoring.classMember.MemberInfoModel;
import consulo.language.editor.refactoring.ui.AbstractMemberSelectionTable;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class MemberSelectionTable extends AbstractMemberSelectionTable<PsiMember, MemberInfo> {

  public MemberSelectionTable(List<MemberInfo> memberInfos, String abstractColumnHeader) {
    this(memberInfos, null, abstractColumnHeader);
  }

  public MemberSelectionTable(List<MemberInfo> memberInfos, MemberInfoModel<PsiMember, MemberInfo> memberInfoModel, String abstractColumnHeader) {
    super(memberInfos, memberInfoModel, abstractColumnHeader);
  }

  @Nullable
  @Override
  protected Object getAbstractColumnValue(MemberInfo memberInfo) {
    return getAbstractColumnValue(memberInfo, myMemberInfoModel);
  }

  @Override
  protected boolean isAbstractColumnEditable(int rowIndex) {
    return isAbstractColumnEditable(myMemberInfos.get(rowIndex), myMemberInfoModel);
  }

  @Override
  protected Image getOverrideIcon(MemberInfo memberInfo) {
    return getOverrideIcon(memberInfo, EMPTY_OVERRIDE_ICON);
  }

  /**
   * Whether the member is made abstract - null when it cannot be abstract.
   */
  public static @Nullable Boolean getAbstractColumnValue(MemberInfo memberInfo, MemberInfoModel<PsiMember, MemberInfo> memberInfoModel) {
    if (!(memberInfo.getMember() instanceof PsiMethod method)) return null;
    if (memberInfo.isStatic()) return null;

    if (method.hasModifierProperty(PsiModifier.ABSTRACT)) {
      Boolean fixedAbstract = memberInfoModel.isFixedAbstract(memberInfo);
      if (fixedAbstract != null) return fixedAbstract;
    }

    if (!memberInfoModel.isAbstractEnabled(memberInfo)) {
      return memberInfoModel.isAbstractWhenDisabled(memberInfo);
    }
    else {
      return memberInfo.isToAbstract() ? Boolean.TRUE : Boolean.FALSE;
    }
  }

  public static boolean isAbstractColumnEditable(MemberInfo info, MemberInfoModel<PsiMember, MemberInfo> memberInfoModel) {
    if (!(info.getMember() instanceof PsiMethod method)) return false;
    if (info.isStatic()) return false;

    if (method.hasModifierProperty(PsiModifier.ABSTRACT)) {
      if (memberInfoModel.isFixedAbstract(info) != null) {
        return false;
      }
    }

    return info.isChecked() && memberInfoModel.isAbstractEnabled(info);
  }

  public static Image getOverrideIcon(MemberInfo memberInfo, Image emptyIcon) {
    if (memberInfo.getMember() instanceof PsiMethod) {
      if (Boolean.TRUE.equals(memberInfo.getOverrides())) {
        return AllIcons.General.OverridingMethod;
      }
      else if (Boolean.FALSE.equals(memberInfo.getOverrides())) {
        return AllIcons.General.ImplementingMethod;
      }
    }
    return emptyIcon;
  }
}
