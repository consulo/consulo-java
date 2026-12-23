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
 */package com.intellij.java.impl.refactoring.ui;

import com.intellij.java.impl.refactoring.util.classMembers.MemberInfo;
import com.intellij.java.language.psi.PsiMember;
import consulo.language.editor.refactoring.classMember.MemberInfoModel;
import consulo.language.editor.refactoring.ui.UnifiedAbstractMemberSelectionTable;
import consulo.localize.LocalizeValue;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The uni UI counterpart of {@link MemberSelectionTable}.
 */
public class UnifiedMemberSelectionTable extends UnifiedAbstractMemberSelectionTable<PsiMember, MemberInfo> {
    @RequiredUIAccess
    public UnifiedMemberSelectionTable(List<MemberInfo> memberInfos, LocalizeValue abstractColumnHeader) {
        this(memberInfos, null, abstractColumnHeader);
    }

    @RequiredUIAccess
    public UnifiedMemberSelectionTable(
        List<MemberInfo> memberInfos,
        @Nullable MemberInfoModel<PsiMember, MemberInfo> memberInfoModel,
        LocalizeValue abstractColumnHeader
    ) {
        super(memberInfos, memberInfoModel, abstractColumnHeader);
    }

    @Override
    protected @Nullable Object getAbstractColumnValue(MemberInfo memberInfo) {
        return MemberSelectionTable.getAbstractColumnValue(memberInfo, myMemberInfoModel);
    }

    @Override
    protected boolean isAbstractColumnEditable(MemberInfo memberInfo) {
        return MemberSelectionTable.isAbstractColumnEditable(memberInfo, myMemberInfoModel);
    }

    @Override
    protected Image getOverrideIcon(MemberInfo memberInfo) {
        return MemberSelectionTable.getOverrideIcon(memberInfo, EMPTY_OVERRIDE_ICON);
    }
}
