// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package com.intellij.java.impl.ig.fixes;

import com.intellij.java.impl.ig.psiutils.CreateSwitchBranchesUtil;
import com.intellij.java.analysis.impl.codeInspection.SwitchUtils;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.inspection.FileModifier;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.util.collection.ContainerUtil;
import one.util.streamex.StreamEx;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.function.Function;

public class CreateMissingSwitchBranchesFix extends BaseSwitchFix {
    private final Set<String> myNames;

    public CreateMissingSwitchBranchesFix(PsiSwitchBlock block, Set<String> names) {
        super(block);
        myNames = names;
    }

    @Override
    public LocalizeValue getText() {
        return getName();
    }

    @Override
    public LocalizeValue getName() {
        return CreateSwitchBranchesUtil.getActionName(myNames);
    }

    @Override
    @RequiredReadAction
    public @Nullable FileModifier getFileModifierForPreview(PsiFile target) {
        PsiSwitchBlock block = myBlock.getElement();
        return block == null ? null : new CreateMissingSwitchBranchesFix(PsiTreeUtil.findSameElementInCopy(block, target), myNames);
    }

    @Override
    protected void invoke() {
        PsiSwitchBlock switchBlock = myBlock.getElement();
        if (switchBlock == null) {
            return;
        }
        PsiExpression switchExpression = switchBlock.getExpression();
        if (switchExpression == null) {
            return;
        }
        PsiClassType switchType = (PsiClassType) switchExpression.getType();
        if (switchType == null) {
            return;
        }
        PsiClass enumClass = switchType.resolve();
        if (enumClass == null) {
            return;
        }
        List<String> allEnumConstants = StreamEx.of(enumClass.getAllFields()).select(PsiEnumConstant.class).map(PsiField::getName).toList();
        Function<PsiSwitchLabelStatementBase, List<String>> caseExtractor =
            label -> ContainerUtil.map(SwitchUtils.findEnumConstants(label), PsiEnumConstant::getName);
        List<PsiSwitchLabelStatementBase> addedLabels = CreateSwitchBranchesUtil
            .createMissingBranches(switchBlock, allEnumConstants, myNames, caseExtractor);
        CreateSwitchBranchesUtil.createTemplate(switchBlock, addedLabels);
    }
}
