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

import com.intellij.java.analysis.impl.codeInsight.daemon.impl.analysis.JavaHighlightUtil;
import com.intellij.java.impl.refactoring.changeSignature.ChangeSignatureProcessor;
import com.intellij.java.impl.refactoring.changeSignature.ParameterInfoImpl;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiSubstitutor;
import com.intellij.java.language.psi.PsiType;
import com.intellij.java.language.psi.util.PsiFormatUtil;
import com.intellij.java.language.psi.util.PsiFormatUtilBase;
import consulo.application.ApplicationManager;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

public class SuperMethodReturnFix implements LocalQuickFix {

    private final PsiType mySuperMethodType;
    private final PsiMethod mySuperMethod;

    public SuperMethodReturnFix(PsiMethod superMethod, PsiType superMethodType) {
        mySuperMethodType = superMethodType;
        mySuperMethod = superMethod;
    }

    @Override
    public LocalizeValue getName() {
        String name = PsiFormatUtil.formatMethod(
            mySuperMethod,
            PsiSubstitutor.EMPTY, PsiFormatUtilBase.SHOW_NAME | PsiFormatUtilBase.SHOW_CONTAINING_CLASS,
            0
        );
        return JavaQuickFixLocalize.fixSuperMethodReturnTypeText(name, JavaHighlightUtil.formatType(mySuperMethodType));
    }

    @Override
    public boolean isAvailable(ProblemDescriptor descriptor) {
        return
            mySuperMethod != null
                && mySuperMethod.isValid()
                && mySuperMethod.getManager().isInProject(mySuperMethod)
                && mySuperMethodType != null
                && mySuperMethodType.isValid();
    }

    @Override
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        if (!FileModificationService.getInstance().prepareFileForWrite(mySuperMethod.getContainingFile())) {
            return;
        }
        ChangeSignatureProcessor processor = new ChangeSignatureProcessor(
            project,
            mySuperMethod,
            false, null,
            mySuperMethod.getName(),
            mySuperMethodType,
            ParameterInfoImpl.fromMethod(mySuperMethod));
        if (ApplicationManager.getApplication().isUnitTestMode()) {
            processor.run();
        }
        else {
            processor.run();
        }
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }
}
