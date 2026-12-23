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

import com.intellij.java.impl.ui.ReferenceEditorComboWithBrowseButton;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.JavaCodeFragment;
import consulo.document.Document;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.editor.ui.EditorComboBox;
import consulo.project.Project;
import consulo.ui.ex.RecentsManager;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.StringUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * A class or package reference editor with completion and the recently entered references - the uni UI counterpart of
 * {@link ReferenceEditorComboWithBrowseButton}, without its chooser button.
 */
public final class UnifiedReferenceEditorCombo {
    /**
     * @param classesAccepted whether classes complete too, not only packages
     */
    @RequiredUIAccess
    public static EditorComboBox create(String text, Project project, boolean classesAccepted, String recentsKey) {
        String initialText = StringUtil.notNullize(text);
        Document document = ReferenceEditorComboWithBrowseButton.createDocument(
            initialText,
            project,
            classesAccepted,
            JavaCodeFragment.VisibilityChecker.EVERYTHING_VISIBLE
        );
        EditorComboBox comboBox = project.getApplication()
            .getInstance(EditorBoxBuilderFactory.class)
            .create(project)
            .document(document)
            .fileType(JavaFileType.INSTANCE)
            .buildComboBox();

        List<String> items = new ArrayList<>();
        if (!initialText.isEmpty()) {
            items.add(initialText);
        }
        List<String> recentEntries = RecentsManager.getInstance(project).getRecentEntries(recentsKey);
        if (recentEntries != null) {
            for (String entry : recentEntries) {
                if (!items.contains(entry)) {
                    items.add(entry);
                }
            }
        }
        comboBox.setItems(items);
        return comboBox;
    }

    private UnifiedReferenceEditorCombo() {
    }
}
