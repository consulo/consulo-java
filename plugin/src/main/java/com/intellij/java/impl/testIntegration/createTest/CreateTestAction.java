/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package com.intellij.java.impl.testIntegration.createTest;

import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.testIntegration.TestFramework;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.ApplicationPropertiesComponent;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.content.LanguageContentFolderScopes;
import consulo.language.content.TestContentFolderTypeProvider;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.intention.ElementIntentionTool;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.ModuleUtilCore;
import consulo.localize.LocalizeValue;
import consulo.module.Module;
import consulo.module.content.ModuleRootManager;
import consulo.module.content.ProjectRootManager;
import consulo.module.content.layer.ContentEntry;
import consulo.module.content.layer.ContentFolder;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.DialogWrapper;
import consulo.ui.ex.awt.Messages;
import consulo.ui.ex.awt.UIUtil;
import consulo.undoRedo.CommandProcessor;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@ExtensionImpl
public class CreateTestAction extends ElementIntentionTool {

  private static final String CREATE_TEST_IN_THE_SAME_ROOT = "create.test.in.the.same.root";

  @Override
  public String getId() {
    return "java.CreateTestAction";
  }

  @Override
  public Language getLanguage() {
    return JavaLanguage.INSTANCE;
  }

  @Override
  public LocalizeValue[] getGroupPath() {
    return new LocalizeValue[]{JavaIntentionLocalize.groupDeclaration()};
  }

  @Override
  public LocalizeValue getDescription() {
    return JavaIntentionLocalize.createTestDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      JavaFileType.INSTANCE,
      JavaIntentionLocalize.createTestBefore(),
      JavaIntentionLocalize.createTestAfter()
    ));
  }

  public LocalizeValue getName() {
    return CodeInsightLocalize.intentionCreateTest();
  }

  @RequiredReadAction
  protected @Nullable LocalizeValue getFixName(IntentionContext context, PsiElement element) {
    if (!isAvailableForElement(element)) return null;

    PsiClass psiClass = getContainingClass(element);

    assert psiClass != null;
    PsiElement leftBrace = psiClass.getLBrace();
    if (leftBrace == null) return null;
    if (element.getTextOffset() >= leftBrace.getTextOffset()) return null;

    //TextRange declarationRange = HighlightNamesUtil.getClassDeclarationTextRange(psiClass);
    //if (!declarationRange.contains(element.getTextRange())) return null;

    return getName();
  }

  @RequiredReadAction
  public static boolean isAvailableForElement(PsiElement element) {
    if (!TestFramework.EXTENSION_NAME.hasAnyExtensions()) return false;

    if (element == null) return false;

    PsiClass psiClass = getContainingClass(element);

    if (psiClass == null) return false;

    Module srcModule = psiClass.getModule();
    return srcModule != null && !psiClass.isAnnotationType() && !(psiClass instanceof PsiAnonymousClass)
      && PsiTreeUtil.getParentOfType(psiClass, PsiClass.class) == null && // inner
      !isUnderTestSources(psiClass);
  }

  private static boolean isUnderTestSources(PsiClass c) {
    ProjectRootManager rm = ProjectRootManager.getInstance(c.getProject());
    VirtualFile f = c.getContainingFile().getVirtualFile();
    return f != null && rm.getFileIndex().isInTestSourceContent(f);
  }

  @Override
  @RequiredReadAction
  @RequiredUIAccess
  public void applyFix(IntentionContext context, PsiElement element) {
    Project project = context.project();
    if (!FileModificationService.getInstance().preparePsiElementForWrite(element)) return;
    Module srcModule = ModuleUtilCore.findModuleForPsiElement(element);
    PsiClass srcClass = getContainingClass(element);

    if (srcClass == null) return;

    PsiDirectory srcDir = element.getContainingFile().getContainingDirectory();
    PsiJavaPackage srcPackage = JavaDirectoryService.getInstance().getPackage(srcDir);

    ApplicationPropertiesComponent propertiesComponent = ApplicationPropertiesComponent.getInstance();
    HashSet<VirtualFile> testFolders = new HashSet<>();
    checkForTestRoots(srcModule, testFolders);
    if (testFolders.isEmpty() && !propertiesComponent.getBoolean(CREATE_TEST_IN_THE_SAME_ROOT, false)) {
      if (Messages.showOkCancelDialog(
        project,
        "Create test in the same source root?",
        "No Test Roots Found",
        UIUtil.getQuestionIcon()
      ) != DialogWrapper.OK_EXIT_CODE) {
        return;
      }

      propertiesComponent.setValue(CREATE_TEST_IN_THE_SAME_ROOT, String.valueOf(true));
    }

    CreateTestDialog d = new CreateTestDialog(project, getName(), srcClass, srcPackage, srcModule);
    d.show();
    if (!d.isOK()) return;

    CommandProcessor.getInstance().executeCommand(
      project,
      () -> {
        TestFramework framework = d.getSelectedTestFrameworkDescriptor();
        TestGenerator generator = TestGenerator.forLanguage(framework.getLanguage());
        generator.generateTest(project, d);
      },
      CodeInsightLocalize.intentionCreateTest().get(),
      this
    );
  }

  @RequiredReadAction
  protected static void checkForTestRoots(Module srcModule, Set<VirtualFile> testFolders) {
    checkForTestRoots(srcModule, testFolders, new HashSet<>());
  }

  @RequiredReadAction
  private static void checkForTestRoots(Module srcModule, Set<VirtualFile> testFolders, Set<Module> processed) {
    boolean isFirst = processed.isEmpty();
    if (!processed.add(srcModule)) return;

    ContentEntry[] entries = ModuleRootManager.getInstance(srcModule).getContentEntries();
    for (ContentEntry entry : entries) {
      for (ContentFolder sourceFolder : entry.getFolders(LanguageContentFolderScopes.of(TestContentFolderTypeProvider.getInstance()))) {
        VirtualFile sourceFolderFile = sourceFolder.getFile();
        if (sourceFolderFile != null) {
          testFolders.add(sourceFolderFile);
        }
      }
    }
    if (isFirst && !testFolders.isEmpty()) return;

    HashSet<Module> modules = new HashSet<>();
    ModuleUtilCore.collectModulesDependsOn(srcModule, modules);
    for (Module module : modules) {
      checkForTestRoots(module, testFolders, processed);
    }
  }

  @Nullable
  private static PsiClass getContainingClass(PsiElement element) {
    PsiClass psiClass = PsiTreeUtil.getParentOfType(element, PsiClass.class, false);
    if (psiClass == null) {
      PsiFile containingFile = element.getContainingFile();
      if (containingFile instanceof PsiClassOwner classOwner) {
        PsiClass[] classes = classOwner.getClasses();
        if (classes.length == 1) {
          return classes[0];
        }
      }
    }
    return psiClass;
  }

  public boolean startInWriteAction() {
    return false;
  }
}