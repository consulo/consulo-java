// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.java.impl.ide.favoritesTreeView;

import com.intellij.java.language.psi.JavaPsiFacade;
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
public class PsiClassFavoriteNodeProvider implements AbstractUrlFavoriteConverter {
    private final Project myProject;

    @Inject
    public PsiClassFavoriteNodeProvider(Project project) {
        myProject = project;
    }

    @Override
    public String getFavoriteTypeId() {
        return "class";
    }

    @Override
    @RequiredReadAction
    public @Nullable Object createBookmarkContext(String url, @Nullable String moduleName) {
        Module module = moduleName == null ? null : ModuleManager.getInstance(myProject).findModuleByName(moduleName);
        GlobalSearchScope scope = module == null ? GlobalSearchScope.allScope(myProject) : GlobalSearchScope.moduleScope(module);
        return JavaPsiFacade.getInstance(myProject).findClass(url, scope);
    }
}
