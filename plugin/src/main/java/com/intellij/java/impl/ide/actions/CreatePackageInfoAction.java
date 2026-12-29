/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
import com.intellij.java.language.psi.JavaDirectoryService;
import com.intellij.java.language.psi.PsiJavaPackage;
import com.intellij.java.language.psi.PsiNameHelper;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ActionImpl;
import consulo.application.dumb.DumbAware;
import consulo.dataContext.DataContext;
import consulo.fileTemplate.AttributesDefaults;
import consulo.fileTemplate.FileTemplate;
import consulo.fileTemplate.FileTemplateManager;
import consulo.ide.action.CreateFromTemplateActionBase;
import consulo.ide.localize.IdeLocalize;
import consulo.ide.util.BackgroundRead;
import consulo.java.localize.JavaLocalize;
import consulo.language.content.LanguageContentFolderScopes;
import consulo.language.editor.util.IdeView;
import consulo.language.psi.PsiDirectory;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.project.Project;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageBoxes;
import consulo.ui.MessageButtonRole;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithAsyncUpdate;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

import static com.intellij.java.language.impl.codeInsight.template.JavaTemplateUtil.INTERNAL_PACKAGE_INFO_TEMPLATE_NAME;

/**
 * @author Bas Leijdekkers
 */
@ActionImpl(id = "NewPackageInfo")
public class CreatePackageInfoAction extends CreateFromTemplateActionBase implements DumbAware, AnActionWithAsyncUpdate {
    public CreatePackageInfoAction() {
        super(
            JavaLocalize.actionCreateNewPackageInfoTitle(),
            JavaLocalize.actionCreateNewPackageInfoDescription(),
            JavaFileType.INSTANCE.getIcon()
        );
    }

    /**
     * The names of the packages which have one of the files already.
     */
    private record ExistingFiles(@Nullable String withPackageInfo, @Nullable String withPackageHtml) {
    }

    @Override
    @RequiredUIAccess
    protected CompletableFuture<@Nullable PsiDirectory> getTargetDirectoryAsync(DataContext dataContext, IdeView view) {
        PsiDirectory[] directories = view.getDirectories();
        if (directories.length == 0) {
            return CompletableFuture.completedFuture(null);
        }

        Project project = directories[0].getProject();
        return BackgroundRead.compute(project, () -> findExistingFiles(directories))
            .thenCompose(existing -> confirm(project, existing))
            .thenCompose(confirmed -> Boolean.TRUE.equals(confirmed)
                ? super.getTargetDirectoryAsync(dataContext, view)
                : CompletableFuture.completedFuture(null));
    }

    @RequiredReadAction
    private static ExistingFiles findExistingFiles(PsiDirectory[] directories) {
        String withPackageHtml = null;
        for (PsiDirectory directory : directories) {
            PsiJavaPackage aPackage = JavaDirectoryService.getInstance().getPackage(directory);
            if (aPackage == null) {
                continue;
            }
            if (directory.findFile(PsiJavaPackage.PACKAGE_INFO_FILE) != null) {
                return new ExistingFiles(aPackage.getQualifiedName(), null);
            }
            if (withPackageHtml == null && directory.findFile("package.html") != null) {
                withPackageHtml = aPackage.getQualifiedName();
            }
        }
        return new ExistingFiles(null, withPackageHtml);
    }

    @RequiredUIAccess
    private static CompletableFuture<Boolean> confirm(Project project, ExistingFiles existing) {
        String withPackageInfo = existing.withPackageInfo();
        if (withPackageInfo != null) {
            MessageBoxes.okError(JavaLocalize.errorPackageAlreadyContainsPackageInfo(withPackageInfo))
                .title(IdeLocalize.titleCannotCreateFile())
                .showAsync(project);
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }

        String withPackageHtml = existing.withPackageHtml();
        if (withPackageHtml != null) {
            return MessageBoxBuilder.<Boolean>create()
                .asQuestion()
                .title(JavaLocalize.errorPackageHtmlFoundTitle())
                .text(JavaLocalize.errorPackageAlreadyContainsPackageHtml(withPackageHtml))
                .button(MessageButtonRole.OK, IdeLocalize.buttonCreate(), Boolean.TRUE)
                .asDefaultButton()
                .button(MessageButtonRole.CANCEL, Boolean.FALSE)
                .asExitButton()
                .showAsync(project);
        }
        return CompletableFuture.completedFuture(Boolean.TRUE);
    }

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent e) {
        return ActionSafeReadLock.run(e, presentation -> {
            if (!presentation.isVisible()) {
                return;
            }

            presentation.setEnabledAndVisible(e.getData(Project.KEY) != null);
        }, presentation -> presentation.setEnabledAndVisible(isAvailable(e.getDataContext()))).toCoroutine();
    }

    @RequiredReadAction
    private static boolean isAvailable(DataContext dataContext) {
        Project project = dataContext.getData(Project.KEY);
        IdeView view = dataContext.getData(IdeView.KEY);
        if (project == null || view == null) {
            return false;
        }
        PsiDirectory[] directories = view.getDirectories();
        if (directories.length == 0) {
            return false;
        }
        ProjectFileIndex projectFileIndex = ProjectRootManager.getInstance(project).getFileIndex();
        JavaDirectoryService directoryService = JavaDirectoryService.getInstance();
        PsiNameHelper nameHelper = PsiNameHelper.getInstance(project);
        for (PsiDirectory directory : directories) {
            if (projectFileIndex.isUnderContentFolderType(directory.getVirtualFile(), LanguageContentFolderScopes.productionAndTest())
                && PsiUtil.isLanguageLevel5OrHigher(directory)) {
                PsiJavaPackage aPackage = directoryService.getPackage(directory);
                if (aPackage != null) {
                    String qualifiedName = aPackage.getQualifiedName();
                    if (StringUtil.isEmpty(qualifiedName) || nameHelper.isQualifiedName(qualifiedName)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Nullable
    @Override
    @RequiredReadAction
    public AttributesDefaults getAttributesDefaults(DataContext dataContext) {
        return new AttributesDefaults(INTERNAL_PACKAGE_INFO_TEMPLATE_NAME).withFixedName(true);
    }

    @Override
    @RequiredUIAccess
    protected CompletableFuture<FileTemplate> getTemplateAsync(Project project, PsiDirectory dir) {
        return CompletableFuture.completedFuture(
            FileTemplateManager.getInstance(project).getInternalTemplate(INTERNAL_PACKAGE_INFO_TEMPLATE_NAME)
        );
    }
}