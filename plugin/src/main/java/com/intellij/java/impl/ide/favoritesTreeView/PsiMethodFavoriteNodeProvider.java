// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.java.impl.ide.favoritesTreeView;

import com.intellij.java.analysis.impl.codeInspection.reference.RefMethodImpl;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.bookmark.AbstractUrlFavoriteConverter;
import consulo.language.psi.PsiManager;
import consulo.project.Project;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

@ExtensionImpl
public class PsiMethodFavoriteNodeProvider implements AbstractUrlFavoriteConverter {
    private final Project myProject;

    @Inject
    public PsiMethodFavoriteNodeProvider(Project project) {
        myProject = project;
    }

    @Override
    public String getFavoriteTypeId() {
        return "method";
    }

    @Override
    @RequiredReadAction
    public @Nullable Object createBookmarkContext(String url, @Nullable String moduleName) {
        return RefMethodImpl.findPsiMethod(PsiManager.getInstance(myProject), url);
    }
}
