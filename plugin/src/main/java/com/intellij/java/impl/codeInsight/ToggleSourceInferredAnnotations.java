/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package com.intellij.java.impl.codeInsight;

import com.intellij.java.impl.codeInsight.javadoc.AnnotationDocGenerator;
import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.PsiModifierListOwner;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.codeEditor.Editor;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.java.impl.codeInsight.JavaCodeInsightSettings;
import consulo.language.Language;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.SingleFixIntentionTool;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.collection.ContainerUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;

import static com.intellij.java.impl.codeInsight.ExternalAnnotationsLineMarkerProvider.getAnnotationOwner;

/**
 * @author peter
 */
@ExtensionImpl
public class ToggleSourceInferredAnnotations extends SingleFixIntentionTool {
    @Override
    public String getId() {
        return "java.ToggleSourceInferredAnnotations";
    }

    @Override
    public Language getLanguage() {
        return JavaLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupAnnotations()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.toggleSourceInferredAnnotationsDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.toggleSourceInferredAnnotationsBefore(),
            JavaIntentionLocalize.toggleSourceInferredAnnotationsAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return LocalizeValue.localizeTODO("Show/Hide Annotations Inferred from Source Code");
    }

    @Override
    @RequiredReadAction
    protected @Nullable LocalizeValue getFixName(IntentionContext context) {
        Editor editor = context.editor();
        PsiFile file = context.file();
        PsiElement leaf = file.findElementAt(editor.getCaretModel().getOffset());
        PsiModifierListOwner owner = getAnnotationOwner(leaf);
        if (owner != null) {
            boolean hasSrcInferredAnnotation =
                ContainerUtil.exists(AnnotationDocGenerator.getAnnotationsToShow(owner), AnnotationDocGenerator::isInferredFromSource);
            if (hasSrcInferredAnnotation) {
                String prefix = JavaCodeInsightSettings.getInstance().SHOW_SOURCE_INFERRED_ANNOTATIONS ? "Hide" : "Show";
                return LocalizeValue.localizeTODO(prefix + " annotations inferred from source code");
            }
        }

        return null;
    }

    @Override
    protected void applyFix(IntentionContext context) {
        Project project = context.project();
        PsiFile file = context.file();
        JavaCodeInsightSettings.getInstance().SHOW_SOURCE_INFERRED_ANNOTATIONS =
            !JavaCodeInsightSettings.getInstance().SHOW_SOURCE_INFERRED_ANNOTATIONS;
        DaemonCodeAnalyzer.getInstance(project).restart(file);
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }
}
