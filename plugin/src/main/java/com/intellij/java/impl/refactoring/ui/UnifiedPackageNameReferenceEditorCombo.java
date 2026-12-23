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
 */package com.intellij.java.impl.refactoring.ui;

import consulo.language.editor.ui.EditorComboBox;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * A package name editor with completion and the recently entered packages - the uni UI counterpart of
 * {@link PackageNameReferenceEditorCombo}, without its package chooser button.
 */
public final class UnifiedPackageNameReferenceEditorCombo {
    @RequiredUIAccess
    public static EditorComboBox create(String text, Project project, String recentsKey) {
        return UnifiedReferenceEditorCombo.create(text, project, false, recentsKey);
    }

    private UnifiedPackageNameReferenceEditorCombo() {
    }
}
