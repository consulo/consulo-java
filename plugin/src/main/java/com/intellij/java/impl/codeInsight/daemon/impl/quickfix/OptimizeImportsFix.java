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

import com.intellij.java.language.psi.PsiJavaFile;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.psi.PsiFile;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;


public class OptimizeImportsFix implements LocalQuickFix {
    private static final Logger LOG = Logger.getInstance(OptimizeImportsFix.class);

    @Override
    public LocalizeValue getName() {
        return JavaQuickFixLocalize.optimizeImportsFix();
    }

    @Override
    public boolean isAvailable(ProblemDescriptor descriptor) {
        PsiFile file = descriptor.getFile();
        return file.getManager().isInProject(file) && file instanceof PsiJavaFile;
    }

    @Override
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        PsiFile file = descriptor.getFile();
        if (!(file instanceof PsiJavaFile)) {
            return;
        }
        if (!FileModificationService.getInstance().prepareFileForWrite(file)) {
            return;
        }

        try {
            JavaCodeStyleManager.getInstance(project).optimizeImports(file);
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
        }
    }

    @Override
    public boolean startInWriteAction() {
        return true;
    }
}
