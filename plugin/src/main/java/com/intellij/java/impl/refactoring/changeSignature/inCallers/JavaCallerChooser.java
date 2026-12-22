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
package com.intellij.java.impl.refactoring.changeSignature.inCallers;

import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.PsiMethod;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.refactoring.changeSignature.CallerChooserBase;
import consulo.language.editor.refactoring.changeSignature.MethodNodeBase;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.Set;
import java.util.function.Consumer;

public class JavaCallerChooser extends CallerChooserBase<PsiMethod> {
    public JavaCallerChooser(
        PsiMethod method,
        Project project,
        LocalizeValue title,
        @Nullable MethodNodeBase<PsiMethod> previousRoot,
        Consumer<Set<PsiMethod>> callback
    ) {
        super(method, project, title, previousRoot, "dummy." + JavaFileType.INSTANCE.getDefaultExtension(), callback);
    }

    @Override
    protected MethodNodeBase<PsiMethod> createTreeNode(@Nullable PsiMethod method, Set<PsiMethod> called) {
        return new JavaMethodNode(method, called, myProject);
    }

    @Override
    @RequiredReadAction
    protected PsiMethod[] findDeepestSuperMethods(PsiMethod method) {
        return method.findDeepestSuperMethods();
    }
}
