/*
 * Copyright 2013-2026 consulo.io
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
package com.intellij.java.language.impl.ui;

import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.util.ClassFilter;
import com.intellij.java.language.util.TreeClassChooser;
import com.intellij.java.language.util.TreeClassChooserFactory;
import consulo.application.concurrent.coroutine.CurrentUICoroutineContext;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.document.Document;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

/**
 * A box for the qualified name of a class, with completion and a class chooser.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
public final class JavaClassEditorBox {
    private JavaClassEditorBox() {
    }

    @RequiredUIAccess
    public static EditorBox create(Project project, String className, LocalizeValue chooserTitle, ClassFilter filter) {
        EditorBox box = project.getApplication().getInstance(EditorBoxBuilderFactory.class)
            .create(project)
            .text(className)
            .build();
        if (project.isDefault()) {
            return box;
        }

        CoroutineScope.launchAsync(
            CurrentUICoroutineContext.of(project.coroutineContext()),
            () -> Coroutine
                .first(ReadLock.<Object, @Nullable Document>apply(
                    ignored -> JavaReferenceEditorUtil.createDocument("", project, true)
                ))
                .then(UIAction.<@Nullable Document, Object>apply(document -> {
                    if (document != null) {
                        String text = StringUtil.notNullize(box.getValue());
                        box.setDocument(document, JavaFileType.INSTANCE);
                        box.setValue(text, false);
                    }
                    return null;
                }))
        );

        // the chooser is a dialog of the old ui
        if (!project.getApplication().isUnifiedApplication()) {
            ActionGroup actions = ActionGroup.newImmutableBuilder()
                .add(DumbAwareAction.create(
                    chooserTitle,
                    LocalizeValue.empty(),
                    PlatformIconGroup.nodesClass(),
                    e -> chooseClass(project, box, chooserTitle, filter)
                ))
                .build();
            ActionToolbar toolbar = ActionToolbarFactory.getInstance()
                .createActionToolbar("JavaClassEditorBox", actions, ActionToolbar.Style.INPLACE);
            toolbar.setTargetUIComponent(box);
            toolbar.updateActionsAsync();
            box.setSuffixComponent(toolbar.getUIComponent());
        }
        return box;
    }

    @RequiredUIAccess
    private static void chooseClass(Project project, EditorBox box, LocalizeValue title, ClassFilter filter) {
        TreeClassChooser chooser = TreeClassChooserFactory.getInstance(project)
            .createNoInnerClassesScopeChooser(title.get(), GlobalSearchScope.allScope(project), filter, null);
        chooser.showDialog();
        PsiClass psiClass = chooser.getSelected();
        if (psiClass != null) {
            box.setValue(psiClass.getQualifiedName());
        }
    }
}
