// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.java.impl.ide.favoritesTreeView;

import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiClass;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.bookmark.AbstractUrlFavoriteConverter;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.project.Project;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

@ExtensionImpl
public class PsiFieldFavoriteNodeProvider implements AbstractUrlFavoriteConverter {
    private final Project myProject;

    @Inject
    public PsiFieldFavoriteNodeProvider(Project project) {
        myProject = project;
    }

    @Override
    public String getFavoriteTypeId() {
        return "field";
    }

    @Override
    @RequiredReadAction
    public @Nullable Object createBookmarkContext(String url, @Nullable String moduleName) {
        String[] paths = url.split(";");
        if (paths.length != 2) {
            return null;
        }
        Module module = moduleName == null ? null : ModuleManager.getInstance(myProject).findModuleByName(moduleName);
        GlobalSearchScope scope = module == null ? GlobalSearchScope.allScope(myProject) : GlobalSearchScope.moduleScope(module);
        PsiClass aClass = JavaPsiFacade.getInstance(myProject).findClass(paths[0], scope);
        return aClass == null ? null : aClass.findFieldByName(paths[1], false);
    }
}
