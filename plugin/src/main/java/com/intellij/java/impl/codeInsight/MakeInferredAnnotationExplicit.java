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

import com.intellij.java.impl.codeInspection.inferNullity.InferNullityAnnotationsAction;
import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.LanguageLevel;
import com.intellij.java.language.codeInsight.AnnotationUtil;
import com.intellij.java.language.codeInsight.InferredAnnotationsManager;
import com.intellij.java.language.codeInsight.NullableNotNullManager;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.codeEditor.Editor;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.WriteCommandAction;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.SingleFixIntentionTool;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiCompiledElement;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiUtilCore;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.util.ModuleUtilCore;
import consulo.localize.LocalizeValue;
import consulo.module.Module;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * @author peter
 */
@ExtensionImpl
public class MakeInferredAnnotationExplicit extends SingleFixIntentionTool {
  private static final LocalizeValue ACTION_NAME = LocalizeValue.localizeTODO("Make Inferred Annotations Explicit");

  @Override
  public String getId() {
    return "java.MakeInferredAnnotationExplicit";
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
    return JavaIntentionLocalize.makeInferredAnnotationExplicitDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      JavaFileType.INSTANCE,
      JavaIntentionLocalize.makeInferredAnnotationExplicitBefore(),
      JavaIntentionLocalize.makeInferredAnnotationExplicitAfter()
    ));
  }

  @Override
  public LocalizeValue getName() {
    return ACTION_NAME;
  }

  @Override
  @RequiredReadAction
  protected @Nullable LocalizeValue getFixName(IntentionContext context) {
    Project project = context.project();
    Editor editor = context.editor();
    PsiFile file = context.file();
    PsiElement leaf = file.findElementAt(editor.getCaretModel().getOffset());
    PsiModifierListOwner owner = ExternalAnnotationsLineMarkerProvider.getAnnotationOwner(leaf);
    if (owner != null && owner.getLanguage().isKindOf(JavaLanguage.INSTANCE) && isWritable(owner) && ModuleUtilCore.findModuleForPsiElement(
      file) != null && PsiUtil.getLanguageLevel(file)
                              .isAtLeast(LanguageLevel.JDK_1_5)) {
      PsiAnnotation[] annotations = InferredAnnotationsManager.getInstance(project).findInferredAnnotations(owner);
      if (annotations.length > 0) {
        String annos = StringUtil.join(annotations, annotation ->
        {
          PsiJavaCodeReferenceElement nameRef = correctAnnotation(annotation).getNameReferenceElement();
          String name = nameRef != null ? nameRef.getReferenceName() : annotation.getQualifiedName();
          return "@" + name + annotation.getParameterList().getText();
        }, " ");
        return LocalizeValue.localizeTODO("Insert '" + annos + "'");
      }
    }

    return null;
  }

  private static boolean isWritable(PsiModifierListOwner owner) {
    if (owner instanceof PsiCompiledElement) {
      return false;
    }

    VirtualFile vFile = PsiUtilCore.getVirtualFile(owner);
    return vFile != null && vFile.isInLocalFileSystem();
  }

  @Override
  protected void applyFix(IntentionContext context) {
    Project project = context.project();
    Editor editor = context.editor();
    PsiFile file = context.file();
    PsiElement leaf = file.findElementAt(editor.getCaretModel().getOffset());
    PsiModifierListOwner owner = ExternalAnnotationsLineMarkerProvider.getAnnotationOwner(leaf);
    assert owner != null;
    PsiModifierList modifierList = owner.getModifierList();
    assert modifierList != null;
    Module module = ModuleUtilCore.findModuleForPsiElement(file);
    assert module != null;

    if (!FileModificationService.getInstance().preparePsiElementForWrite(owner)) {
      return;
    }

    JavaPsiFacade facade = JavaPsiFacade.getInstance(project);

    for (PsiAnnotation inferred : InferredAnnotationsManager.getInstance(project).findInferredAnnotations(owner)) {
      PsiAnnotation toInsert = correctAnnotation(inferred);
      String qname = toInsert.getQualifiedName();
      assert qname != null;
      if (facade.findClass(qname, file.getResolveScope()) == null && !InferNullityAnnotationsAction.addAnnotationsDependency(project,
                                                                                                                             Collections.singleton(
                                                                                                                               module),
                                                                                                                             qname,
                                                                                                                             ACTION_NAME)) {
        return;
      }

      WriteCommandAction.runWriteCommandAction(project,
                                               () -> DumbService.getInstance(project)
                                                                .withAlternativeResolveEnabled(() -> JavaCodeStyleManager.getInstance(
                                                                  project)
                                                                                                                         .shortenClassReferences(
                                                                                                                           modifierList.addAfter(
                                                                                                                             toInsert,
                                                                                                                             null))));
    }


  }

  private static PsiAnnotation correctAnnotation(PsiAnnotation annotation) {
    Project project = annotation.getProject();
    JavaPsiFacade facade = JavaPsiFacade.getInstance(project);
    GlobalSearchScope allScope = GlobalSearchScope.allScope(project);
    NullableNotNullManager nnnm = NullableNotNullManager.getInstance(project);
    if (AnnotationUtil.NULLABLE.equals(annotation.getQualifiedName()) && facade.findClass(nnnm.getDefaultNullable(), allScope) != null) {
      return facade.getElementFactory().createAnnotationFromText("@" + nnnm.getDefaultNullable(), null);
    }

    if (AnnotationUtil.NOT_NULL.equals(annotation.getQualifiedName()) && facade.findClass(nnnm.getDefaultNotNull(), allScope) != null) {
      return facade.getElementFactory().createAnnotationFromText("@" + nnnm.getDefaultNotNull(), null);
    }
    return annotation;
  }

  @Override
  @RequiredReadAction
  protected IntentionPreviewInfo generatePreview(IntentionContext previewContext) {
    Project project = previewContext.project();
    Editor editor = previewContext.editor();
    PsiFile psiFile = previewContext.file();
    PsiElement leaf = psiFile.findElementAt(editor.getCaretModel().getOffset());
    PsiModifierListOwner owner = ExternalAnnotationsLineMarkerProvider.getAnnotationOwner(leaf);
    PsiModifierList modifierList = owner == null ? null : owner.getModifierList();
    if (modifierList == null) {
      return IntentionPreviewInfo.EMPTY;
    }
    JavaCodeStyleManager codeStyleManager = JavaCodeStyleManager.getInstance(project);
    for (PsiAnnotation inferred : InferredAnnotationsManager.getInstance(project).findInferredAnnotations(owner)) {
      codeStyleManager.shortenClassReferences(modifierList.addAfter(correctAnnotation(inferred), null));
    }
    return IntentionPreviewInfo.DIFF;
  }

  @Override
  public boolean startInWriteAction() {
    return false;
  }
}
