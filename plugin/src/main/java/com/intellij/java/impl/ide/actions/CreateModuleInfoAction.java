/*
 * Copyright 2000-2017 JetBrains s.r.o.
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
package com.intellij.java.impl.ide.actions;

import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.impl.psi.impl.light.LightJavaModule;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ActionImpl;
import consulo.dataContext.DataContext;
import consulo.fileTemplate.AttributesDefaults;
import consulo.fileTemplate.FileTemplate;
import consulo.fileTemplate.FileTemplateManager;
import consulo.ide.action.CreateFromTemplateActionBase;
import consulo.ide.util.BackgroundRead;
import consulo.java.localize.JavaLocalize;
import consulo.language.content.LanguageContentFolderScopes;
import consulo.language.editor.util.IdeView;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.search.FilenameIndex;
import consulo.module.Module;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithAsyncUpdate;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static com.intellij.java.language.impl.codeInsight.template.JavaTemplateUtil.INTERNAL_MODULE_INFO_TEMPLATE_NAME;
import static com.intellij.java.language.psi.PsiJavaModule.MODULE_INFO_CLASS;
import static com.intellij.java.language.psi.PsiJavaModule.MODULE_INFO_FILE;

@ActionImpl(id = "NewModuleInfo")
public class CreateModuleInfoAction extends CreateFromTemplateActionBase implements AnActionWithAsyncUpdate {
    public CreateModuleInfoAction() {
        super(
            JavaLocalize.actionCreateNewModuleInfoTitle(),
            JavaLocalize.actionCreateNewModuleInfoDescription(),
            JavaFileType.INSTANCE.getIcon()
        );
    }

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent e) {
        return ActionSafeReadLock.run(e, presentation -> {
            if (!presentation.isVisible()) {
                return;
            }
            // the target directory comes from the IdeView, which only a project provides
            presentation.setEnabledAndVisible(e.getData(Project.KEY) != null);
        }, presentation -> {
            DataContext ctx = e.getDataContext();
            boolean available = Optional.ofNullable(ctx.getData(IdeView.KEY))
                .map(view -> findSourceRoot(view.getDirectories()))
                .filter(PsiUtil::isLanguageLevel9OrHigher)
                .map(PsiElement::getModule)
                .map(
                    module -> FilenameIndex.getVirtualFilesByName(
                        module.getProject(),
                        MODULE_INFO_FILE,
                        GlobalSearchScope.moduleScope(module)
                    ).isEmpty()
                )
                .orElse(false);
            presentation.setEnabledAndVisible(available);
        }).toCoroutine();
    }

    @Override
    @RequiredUIAccess
    protected CompletableFuture<@Nullable PsiDirectory> getTargetDirectoryAsync(DataContext ctx, IdeView view) {
        PsiDirectory[] directories = view.getDirectories();
        return directories.length == 0
            ? CompletableFuture.completedFuture(null)
            : BackgroundRead.compute(directories[0].getProject(), () -> findSourceRoot(directories));
    }

    @RequiredReadAction
    private static @Nullable PsiDirectory findSourceRoot(PsiDirectory[] directories) {
        if (directories.length == 1) {
            PsiDirectory psiDir = directories[0];
            VirtualFile vDir = psiDir.getVirtualFile();
            ProjectFileIndex index = ProjectRootManager.getInstance(psiDir.getProject()).getFileIndex();
            if (vDir.equals(index.getSourceRootForFile(vDir))
                && index.isUnderContentFolderType(vDir, LanguageContentFolderScopes.onlyProduction())) {
                return psiDir;
            }
        }

        return null;
    }

    @Override
    @RequiredUIAccess
    protected CompletableFuture<FileTemplate> getTemplateAsync(Project project, PsiDirectory dir) {
        return CompletableFuture.completedFuture(
            FileTemplateManager.getInstance(project).getInternalTemplate(INTERNAL_MODULE_INFO_TEMPLATE_NAME)
        );
    }

    @Override
    @RequiredReadAction
    protected AttributesDefaults getAttributesDefaults(DataContext ctx) {
        return new AttributesDefaults(MODULE_INFO_CLASS).withFixedName(true);
    }

    @Override
    protected Map<String, String> getLiveTemplateDefaults(DataContext ctx, PsiFile file) {
        Module module = ctx.getData(Module.KEY);
        return Collections.singletonMap("MODULE_NAME", module != null ? LightJavaModule.moduleName(module.getName()) : "module_name");
    }
}