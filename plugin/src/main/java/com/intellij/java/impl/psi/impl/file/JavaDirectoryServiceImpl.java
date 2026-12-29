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
 */

package com.intellij.java.impl.psi.impl.file;

import com.intellij.java.language.impl.codeInsight.template.JavaTemplateUtil;
import com.intellij.java.language.LanguageLevel;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.impl.core.CoreJavaDirectoryService;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.component.ServiceImpl;
import consulo.fileTemplate.FileTemplate;
import consulo.fileTemplate.FileTemplateManager;
import consulo.fileTemplate.FileTemplateUtil;
import consulo.ide.action.ui.CreateFromTemplateDialog;
import consulo.java.language.module.extension.JavaModuleExtension;
import consulo.language.psi.PsiBundle;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.language.util.ModuleUtilCore;
import consulo.logging.Logger;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRunner;
import consulo.project.Project;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Singleton;

import java.util.Collections;
import java.util.Map;

/**
 * @author max
 */
@Singleton
@ServiceImpl
public class JavaDirectoryServiceImpl extends CoreJavaDirectoryService {
  private static final Logger LOG = Logger.getInstance(JavaDirectoryServiceImpl.class);

  @Override
  public PsiJavaPackage getPackage(PsiDirectory dir) {
    ProjectFileIndex projectFileIndex = ProjectRootManager.getInstance(dir.getProject()).getFileIndex();
    String packageName = projectFileIndex.getPackageNameByDirectory(dir.getVirtualFile());
    if (packageName == null) {
      return null;
    }
    return JavaPsiFacade.getInstance(dir.getProject()).findPackage(packageName);
  }

  @Override
  public PsiClass createClass(PsiDirectory dir, String name) throws IncorrectOperationException {
    return createClassFromTemplate(dir, name, JavaTemplateUtil.INTERNAL_CLASS_TEMPLATE_NAME);
  }

  @Override
  public PsiClass createClass(PsiDirectory dir, String name, String templateName) throws IncorrectOperationException {
    return createClassFromTemplate(dir, name, templateName);
  }

  @Override
  public PsiClass createClass(PsiDirectory dir, String name, String templateName, boolean askForUndefinedVariables) throws IncorrectOperationException {
    return createClass(dir, name, templateName, askForUndefinedVariables, Collections.<String, String>emptyMap());
  }

  @Override
  public PsiClass createClass(PsiDirectory dir,
                              String name,
                              String templateName,
                              boolean askForUndefinedVariables,
                              Map<String, String> additionalProperties) throws IncorrectOperationException {
    return createClassFromTemplate(dir, name, templateName, askForUndefinedVariables, additionalProperties);
  }

  @Override
  public PsiClass createInterface(PsiDirectory dir, String name) throws IncorrectOperationException {
    String templateName = JavaTemplateUtil.INTERNAL_INTERFACE_TEMPLATE_NAME;
    PsiClass someClass = createClassFromTemplate(dir, name, templateName);
    if (!someClass.isInterface()) {
      throw new IncorrectOperationException(getIncorrectTemplateMessage(dir.getProject(), templateName));
    }
    return someClass;
  }

  @Override
  public PsiClass createEnum(PsiDirectory dir, String name) throws IncorrectOperationException {
    String templateName = JavaTemplateUtil.INTERNAL_ENUM_TEMPLATE_NAME;
    PsiClass someClass = createClassFromTemplate(dir, name, templateName);
    if (!someClass.isEnum()) {
      throw new IncorrectOperationException(getIncorrectTemplateMessage(dir.getProject(), templateName));
    }
    return someClass;
  }

  @Override
  public PsiClass createAnnotationType(PsiDirectory dir, String name) throws IncorrectOperationException {
    String templateName = JavaTemplateUtil.INTERNAL_ANNOTATION_TYPE_TEMPLATE_NAME;
    PsiClass someClass = createClassFromTemplate(dir, name, templateName);
    if (!someClass.isAnnotationType()) {
      throw new IncorrectOperationException(getIncorrectTemplateMessage(dir.getProject(), templateName));
    }
    return someClass;
  }

  private static PsiClass createClassFromTemplate(PsiDirectory dir, String name, String templateName) throws IncorrectOperationException {
    return createClassFromTemplate(dir, name, templateName, false, Collections.<String, String>emptyMap());
  }

  private static PsiClass createClassFromTemplate(PsiDirectory dir,
                                                  String name,
                                                  String templateName,
                                                  boolean askToDefineVariables,
                                                  Map<String, String> additionalProperties) throws IncorrectOperationException {
    //checkCreateClassOrInterface(dir, name);

    Project project = dir.getProject();
    FileTemplate template = FileTemplateManager.getInstance(project).getInternalTemplate(templateName);

    Map<String, Object> properties = FileTemplateManager.getInstance(project).getDefaultVariables();
    properties.put(FileTemplate.ATTRIBUTE_NAME, name);
    properties.putAll(additionalProperties);

    if (askToDefineVariables && CreateFromTemplateDialog.hasSomethingToAsk(dir, template, null, properties)) {
      // this method answers at once and a dialog does not: the class is created, and opened, when the dialog is answered
      CreateFromTemplateDialog.createAsync(dir, template, null, properties).thenAccept(result -> {
        if (result.element() instanceof Navigatable navigatable) {
          NavigationRunner.navigate(project, navigatable, true);
        }
      });
      return null;
    }

    String ext = JavaFileType.INSTANCE.getDefaultExtension();
    String fileName = name + "." + ext;

    PsiElement element;
    try {
      element = FileTemplateUtil.createFromTemplate(template, fileName, properties, dir);
    } catch (IncorrectOperationException e) {
      throw e;
    } catch (Exception e) {
      if (askToDefineVariables) {
        // a mistake in the template is shown to the user who creates the class
        throw new IncorrectOperationException(e.getMessage(), e);
      }
      LOG.error(e);
      return null;
    }
    if (element == null) {
      return null;
    }
    PsiJavaFile file = (PsiJavaFile) element.getContainingFile();
    PsiClass[] classes = file.getClasses();
    if (classes.length < 1) {
      throw new IncorrectOperationException(getIncorrectTemplateMessage(dir.getProject(), templateName));
    }
    return classes[0];
  }

  private static String getIncorrectTemplateMessage(Project project, String templateName) {
    return PsiBundle.message("psi.error.incorroect.class.template.message", FileTemplateManager.getInstance(project).internalTemplateToSubject(templateName), templateName);
  }

  @Override
  public void checkCreateClass(PsiDirectory dir, String name) throws IncorrectOperationException {
    checkCreateClassOrInterface(dir, name);
  }

  public static void checkCreateClassOrInterface(PsiDirectory directory, String name) throws IncorrectOperationException {
    PsiUtil.checkIsIdentifier(directory.getManager(), name);

    String fileName = name + "." + JavaFileType.INSTANCE.getDefaultExtension();
    directory.checkCreateFile(fileName);

    PsiNameHelper helper = PsiNameHelper.getInstance(directory.getProject());
    PsiJavaPackage aPackage = JavaDirectoryService.getInstance().getPackage(directory);
    String qualifiedName = aPackage == null ? null : aPackage.getQualifiedName();
    if (!StringUtil.isEmpty(qualifiedName) && !helper.isQualifiedName(qualifiedName)) {
      throw new IncorrectOperationException("Cannot create class in invalid package: '" + qualifiedName + "'");
    }
  }

  @Override
  public boolean isSourceRoot(PsiDirectory dir) {
    VirtualFile file = dir.getVirtualFile();
    VirtualFile sourceRoot = ProjectRootManager.getInstance(dir.getProject()).getFileIndex().getSourceRootForFile(file);
    return file.equals(sourceRoot);
  }

  @Override
  public LanguageLevel getLanguageLevel(PsiDirectory dir) {
    JavaModuleExtension extension = ModuleUtilCore.getExtension(dir, JavaModuleExtension.class);
    return extension == null ? LanguageLevel.HIGHEST : extension.getLanguageLevel();
  }
}
