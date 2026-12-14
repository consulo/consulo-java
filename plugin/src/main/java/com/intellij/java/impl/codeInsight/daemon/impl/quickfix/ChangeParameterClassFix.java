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

/**
 * Created by IntelliJ IDEA.
 * User: cdr
 * Date: Nov 13, 2002
 * Time: 3:26:50 PM
 * To change this template use Options | File Templates.
 */
package com.intellij.java.impl.codeInsight.daemon.impl.quickfix;

import consulo.ui.UIAccess;
import com.intellij.java.impl.codeInsight.CodeInsightUtil;
import com.intellij.java.impl.codeInsight.generation.OverrideImplementUtil;
import com.intellij.java.impl.codeInsight.generation.PsiMethodMember;
import com.intellij.java.language.impl.codeInsight.generation.OverrideImplementExploreUtil;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiClassType;
import com.intellij.java.language.psi.infos.CandidateInfo;
import consulo.application.ApplicationManager;
import consulo.codeEditor.Editor;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.util.LanguageUndoUtil;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.util.collection.ContainerUtil;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.function.Function;

public class ChangeParameterClassFix extends ExtendsListFix {
    public ChangeParameterClassFix(PsiClass aClassToExtend, PsiClassType parameterClass) {
        super(aClassToExtend, parameterClass, true);
    }

    @Override
    public boolean isAvailable(
        Project project,
        PsiFile file,
        PsiElement startElement,
        PsiElement endElement
    ) {
        return
            super.isAvailable(project, file, startElement, endElement)
                && myClassToExtendFrom != null
                && myClassToExtendFrom.isValid()
                && myClassToExtendFrom.getQualifiedName() != null
            ;
    }

    @Override
    public void invoke(
        Project project,
        PsiFile file,
        @Nullable Editor editor,
        PsiElement startElement,
        PsiElement endElement
    ) {
        final PsiClass myClass = (PsiClass) startElement;
        if (!FileModificationService.getInstance().prepareFileForWrite(file)) {
            return;
        }
        ApplicationManager.getApplication().runWriteAction(
            new Runnable() {
                @Override
                public void run() {
                    invokeImpl(myClass);
                }
            }
        );
        UIAccess uiAccess = UIAccess.current();
        // the editor is not available at once, the methods are implemented when the file is opened
        CodeInsightUtil.positionCursorAsync(project, myClass.getContainingFile(), myClass).whenCompleteAsync((editor1, error) -> {
            if (error != null || editor1 == null || editor1.isDisposed() || project.isDisposed() || !myClass.isValid()) {
                return;
            }
            final Collection<CandidateInfo> toImplement = OverrideImplementExploreUtil.getMethodsToOverrideImplement(myClass, true);
            if (!toImplement.isEmpty()) {
                if (ApplicationManager.getApplication().isUnitTestMode()) {
                    ApplicationManager.getApplication().runWriteAction(
                        new Runnable() {
                            @Override
                            public void run() {
                                Collection<PsiMethodMember> members =
                                    ContainerUtil.map2List(toImplement, new Function<CandidateInfo, PsiMethodMember>() {
                                        @Override
                                        public PsiMethodMember apply(CandidateInfo s) {
                                            return new PsiMethodMember(s);
                                        }
                                    });
                                OverrideImplementUtil.overrideOrImplementMethodsInRightPlace(editor1, myClass, members, false);
                            }
                        });
                }
                else {
                    //SCR 12599
                    editor1.getCaretModel().moveToOffset(myClass.getTextRange().getStartOffset());

                    OverrideImplementUtil.chooseAndImplementMethods(project, editor1, myClass);
                }
            }
        }, uiAccess);
        LanguageUndoUtil.markPsiFileForUndo(file);
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }
}
