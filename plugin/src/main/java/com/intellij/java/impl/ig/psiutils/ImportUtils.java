/*
 * Copyright 2003-2013 Dave Griffith, Bas Leijdekkers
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
package com.intellij.java.impl.ig.psiutils;

import com.intellij.java.codeserver.core.JavaPsiModuleUtil;
import com.intellij.java.analysis.impl.codeInsight.daemon.impl.analysis.JavaModuleGraphUtil;
import com.intellij.java.impl.psi.codeStyle.JavaCodeStyleSettings;
import com.intellij.java.language.impl.psi.util.ImportsUtil;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.search.PsiShortNamesCache;
import com.intellij.java.language.psi.util.ClassUtil;
import com.intellij.java.language.psi.util.InheritanceUtil;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.application.util.CachedValueProvider;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.util.lang.ThreeState;
import consulo.util.lang.ref.Ref;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiModificationTracker;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.util.LanguageCachedValueUtil;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.StringUtil;
import com.siyeh.HardcodedMethodConstants;
import com.siyeh.ig.psiutils.ClassUtils;

import org.jspecify.annotations.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ImportUtils {

  private ImportUtils() {
  }

  /**
   * Optimizes module imports for a given Java file by removing redundant module import statements.
   * A module import is redundant when another (explicit or implicit) module import already
   * transitively reads the same target module.
   *
   * @param file the Java file for which module imports need to be optimized
   * @return a list of optimized module import statements.
   */
  public static List<PsiImportModuleStatement> optimizeModuleImports(PsiJavaFile file) {
    return LanguageCachedValueUtil.getCachedValue(file, () -> {
      PsiImportList importList = file.getImportList();
      if (importList == null) {
        return CachedValueProvider.Result.create(List.<PsiImportModuleStatement>of(), PsiModificationTracker.MODIFICATION_COUNT);
      }
      List<PsiImportModuleStatement> statements = Arrays.asList(importList.getImportModuleStatements());
      List<PsiImportModuleStatement> implicit =
        ContainerUtil.filterIsInstance(ImportsUtil.getAllImplicitImports(file), PsiImportModuleStatement.class);
      List<PsiImportModuleStatement> results = new ArrayList<>(statements);
      Map<PsiImportModuleStatement, PsiJavaModule> modules = new HashMap<>();
      Map<PsiJavaModule, Set<PsiJavaModule>> dependencies = new HashMap<>();
      Set<PsiImportModuleStatement> toDelete = new HashSet<>();
      List<PsiImportModuleStatement> allImports = ContainerUtil.concat(implicit, statements);
      for (PsiImportModuleStatement current : statements) {
        PsiJavaModule currentModule = modules.computeIfAbsent(current, m -> m.resolveTargetModule());
        if (currentModule == null) {
          continue;
        }
        for (PsiImportModuleStatement higher : allImports) {
          if (toDelete.contains(higher)) {
            continue;
          }
          if (higher == current) {
            continue;
          }
          PsiJavaModule higherModule = modules.computeIfAbsent(higher, m -> m.resolveTargetModule());
          if (higherModule == null) {
            continue;
          }
          Set<PsiJavaModule> higherDependencies =
            dependencies.computeIfAbsent(higherModule, m -> JavaPsiModuleUtil.getAllTransitiveModulesIncludeCurrent(m));
          if (higherDependencies.contains(currentModule)) {
            toDelete.add(current);
            break;
          }
        }
      }
      results.removeAll(toDelete);
      return CachedValueProvider.Result.create(results, PsiModificationTracker.MODIFICATION_COUNT);
    });
  }

  /**
   * Represents the kinds of conflict a name can have with on-demand and/or module imports.
   */
  public enum OnDemandImportConflict {
    NO_CONFLICTS(false, false),
    ON_DEMAND_IMPORT_CONFLICTS(true, false),
    MODULE_CONFLICTS(false, true),
    ON_DEMAND_AND_MODULE_CONFLICT(true, true);

    private final boolean myConflictForOnDemand;
    private final boolean myConflictForModules;

    OnDemandImportConflict(boolean conflictForOnDemand, boolean conflictForModules) {
      myConflictForOnDemand = conflictForOnDemand;
      myConflictForModules = conflictForModules;
    }

    /**
     * @return true if there is a conflict related to on-demand imports, false otherwise.
     */
    public boolean hasConflictForOnDemand() {
      return myConflictForOnDemand;
    }

    /**
     * @return true if there is a conflict related to module imports, false otherwise.
     */
    public boolean hasConflictForModules() {
      return myConflictForModules;
    }

    static OnDemandImportConflict from(boolean conflictForOnDemand, boolean conflictForModules) {
      if (conflictForOnDemand && conflictForModules) {
        return ON_DEMAND_AND_MODULE_CONFLICT;
      }
      else if (conflictForOnDemand) {
        return ON_DEMAND_IMPORT_CONFLICTS;
      }
      else if (conflictForModules) {
        return MODULE_CONFLICTS;
      }
      else {
        return NO_CONFLICTS;
      }
    }
  }

  public static ImportUtils.ImplicitImportChecker createImplicitImportChecker(PsiJavaFile file) {
    return new ImplicitImportChecker(file);
  }

  /**
   * The ImplicitImportChecker class provides functionality to check if a given import is implicitly
   * imported in the context of a PsiJavaFile. It tracks both static member imports and package imports.
   */
  public static class ImplicitImportChecker {

    private final Map<String, PsiImportStaticStatement> myStaticImportStatements = new HashMap<>();
    private final Set<PsiImportModuleStatement> myModulesStatements = new HashSet<>();
    private final Map<String, PsiImportStatement> myPackageStatements = new HashMap<>();

    private final Map<ImplicitCacheItem, Boolean> myCache = new HashMap<>();

    private ImplicitImportChecker(PsiJavaFile file) {
      for (PsiImportStatementBase anImport : ImportsUtil.getAllImplicitImports(file)) {
        if (anImport instanceof PsiImportStaticStatement staticStatement) {
          PsiJavaCodeReferenceElement importReference = staticStatement.getImportReference();
          if (importReference == null) continue;
          String referenceName = importReference.getQualifiedName();
          if (referenceName == null) continue;
          myStaticImportStatements.put(staticStatement.isOnDemand() ? referenceName : StringUtil.getPackageName(referenceName),
                                       staticStatement);
        }
        else if (anImport instanceof PsiImportModuleStatement moduleStatement) {
          myModulesStatements.add(moduleStatement);
        }
        else if (anImport instanceof PsiImportStatement packageStatement) {
          String qualifiedName = packageStatement.getQualifiedName();
          if (qualifiedName == null || !packageStatement.isOnDemand()) continue;
          myPackageStatements.put(qualifiedName, packageStatement);
        }
      }
    }

    record ImplicitCacheItem(String qName, boolean isStatic, OnDemandImportConflict conflicts) {
    }

    public boolean isImplicitlyImported(String qName, boolean isStatic) {
      return isImplicitlyImported(qName, isStatic, OnDemandImportConflict.NO_CONFLICTS);
    }

    public boolean isImplicitlyImported(String qName, boolean isStatic, OnDemandImportConflict conflicts) {
      ImplicitCacheItem cacheItem = new ImplicitCacheItem(qName, isStatic, conflicts);
      Boolean result = myCache.get(cacheItem);
      if (result != null) return result;
      String packageOrClassName = StringUtil.getPackageName(qName);
      String className = ClassUtil.extractClassName(qName);
      if (!isStatic) {
        if (conflicts == OnDemandImportConflict.NO_CONFLICTS) {
          for (PsiImportModuleStatement psiImportModuleStatement : myModulesStatements) {
            PsiPackageAccessibilityStatement importedPackage = psiImportModuleStatement.findImportedPackage(packageOrClassName);
            if (importedPackage == null) continue;
            PsiJavaCodeReferenceElement reference = importedPackage.getPackageReference();
            if (reference == null) continue;
            PsiElement resolved = reference.resolve();
            if (resolved instanceof PsiJavaPackage psiPackage) {
              if (psiPackage.containsClassNamed(className)) {
                myCache.put(cacheItem, true);
                return true;
              }
            }
          }
        }
        if (!conflicts.hasConflictForOnDemand() && myPackageStatements.containsKey(packageOrClassName)) {
          myCache.put(cacheItem, true);
          return true;
        }
      }
      else {
        if (!conflicts.hasConflictForOnDemand()) {
          PsiImportStaticStatement psiImportStaticStatement = myStaticImportStatements.get(packageOrClassName);
          if (psiImportStaticStatement != null) {
            if (psiImportStaticStatement.isOnDemand()) {
              myCache.put(cacheItem, true);
              return true;
            }
            PsiJavaCodeReferenceElement reference = psiImportStaticStatement.getImportReference();
            if (reference == null) {
              myCache.put(cacheItem, false);
              return false;
            }
            String qualifiedName = reference.getQualifiedName();
            boolean equals = qName.equals(qualifiedName);
            myCache.put(cacheItem, equals);
            return equals;
          }
        }
      }
      myCache.put(cacheItem, false);
      return false;
    }
  }

  public static void addImportIfNeeded(PsiClass aClass, PsiElement context) {
    PsiFile file = context.getContainingFile();
    if (!(file instanceof PsiJavaFile)) {
      return;
    }
    PsiJavaFile javaFile = (PsiJavaFile) file;
    PsiClass outerClass = aClass.getContainingClass();
    if (outerClass == null) {
      if (PsiTreeUtil.isAncestor(javaFile, aClass, true)) {
        return;
      }
    } else {
      if (PsiTreeUtil.isAncestor(outerClass, context, true) &&
          !PsiTreeUtil.isAncestor(outerClass.getModifierList(), context, true)) {
        return;
      }
    }
    String qualifiedName = aClass.getQualifiedName();
    if (qualifiedName == null) {
      return;
    }
    PsiImportList importList = javaFile.getImportList();
    if (importList == null) {
      return;
    }
    String containingPackageName = javaFile.getPackageName();
    String packageName = ClassUtil.extractPackageName(qualifiedName);
    if (containingPackageName.equals(packageName) || importList.findSingleClassImportStatement(qualifiedName) != null) {
      return;
    }
    if (importList.findOnDemandImportStatement(packageName) != null &&
        !hasDefaultImportConflict(qualifiedName, javaFile) && !hasOnDemandImportConflict(qualifiedName, javaFile)) {
      return;
    }
    Project project = importList.getProject();
    JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(project);
    PsiElementFactory elementFactory = psiFacade.getElementFactory();
    PsiImportStatement importStatement = elementFactory.createImportStatement(aClass);
    importList.add(importStatement);
  }

  private static boolean nameCanBeStaticallyImported(String fqName, String memberName, PsiElement context) {
    PsiClass containingClass = PsiTreeUtil.getParentOfType(context, PsiClass.class);
    if (containingClass == null) {
      return false;
    }
    if (InheritanceUtil.isInheritor(containingClass, fqName)) {
      return true;
    }
    PsiField field = containingClass.findFieldByName(memberName, true);
    if (field != null) {
      return false;
    }
    PsiMethod[] methods = containingClass.findMethodsByName(memberName, true);
    if (methods.length > 0) {
      return false;
    }
    return !hasOnDemandImportStaticConflict(fqName, memberName, context, true) &&
        !hasExactImportStaticConflict(fqName, memberName, context);
  }

  public static boolean nameCanBeImported(String fqName, PsiElement context) {
    PsiClass containingClass = PsiTreeUtil.getParentOfType(context, PsiClass.class);
    if (containingClass != null) {
      if (fqName.equals(containingClass.getQualifiedName())) {
        return true;
      }
      String shortName = ClassUtil.extractClassName(fqName);
      PsiClass[] innerClasses = containingClass.getAllInnerClasses();
      for (PsiClass innerClass : innerClasses) {
        if (innerClass.hasModifierProperty(PsiModifier.PRIVATE)) {
          continue;
        }
        if (innerClass.hasModifierProperty(PsiModifier.PACKAGE_LOCAL)) {
          if (!ClassUtils.inSamePackage(innerClass, containingClass)) {
            continue;
          }
        }
        String className = innerClass.getName();
        if (shortName.equals(className)) {
          return false;
        }
      }
      PsiField field = containingClass.findFieldByName(shortName, false);
      if (field != null) {
        return false;
      }
      field = containingClass.findFieldByName(shortName, true);
      if (field != null && PsiUtil.isAccessible(field, containingClass, null)) {
        return false;
      }
    }
    PsiJavaFile file = PsiTreeUtil.getParentOfType(context, PsiJavaFile.class);
    if (file == null) {
      return false;
    }
    if (hasExactImportConflict(fqName, file)) {
      return false;
    }
    if (hasOnDemandImportConflict(fqName, file, true)) {
      return false;
    }
    if (containsConflictingReference(file, fqName)) {
      return false;
    }
    if (containsConflictingClass(fqName, file)) {
      return false;
    }
    return !containsConflictingClassName(fqName, file);
  }

  private static boolean containsConflictingClassName(String fqName, PsiJavaFile file) {
    int lastDotIndex = fqName.lastIndexOf((int) '.');
    String shortName = fqName.substring(lastDotIndex + 1);
    PsiClass[] classes = file.getClasses();
    for (PsiClass aClass : classes) {
      if (shortName.equals(aClass.getName())) {
        return true;
      }
    }
    return false;
  }

  private static boolean hasExactImportConflict(String fqName, PsiJavaFile file) {
    PsiImportList imports = file.getImportList();
    if (imports == null) {
      return false;
    }
    PsiImportStatement[] importStatements = imports.getImportStatements();
    int lastDotIndex = fqName.lastIndexOf((int) '.');
    String shortName = fqName.substring(lastDotIndex + 1);
    String dottedShortName = '.' + shortName;
    for (PsiImportStatement importStatement : importStatements) {
      if (importStatement.isOnDemand()) {
        continue;
      }
      String importName = importStatement.getQualifiedName();
      if (importName == null) {
        return false;
      }
      if (!importName.equals(fqName) && importName.endsWith(dottedShortName)) {
        return true;
      }
    }
    return false;
  }

  private static boolean hasExactImportStaticConflict(String qualifierClass, String memberName, PsiElement context) {
    PsiFile file = context.getContainingFile();
    if (!(file instanceof PsiJavaFile)) {
      return false;
    }
    PsiJavaFile javaFile = (PsiJavaFile) file;
    PsiImportList importList = javaFile.getImportList();
    if (importList == null) {
      return false;
    }
    PsiImportStaticStatement[] importStaticStatements = importList.getImportStaticStatements();
    for (PsiImportStaticStatement importStaticStatement :
        importStaticStatements) {
      if (importStaticStatement.isOnDemand()) {
        continue;
      }
      String name = importStaticStatement.getReferenceName();
      if (!memberName.equals(name)) {
        continue;
      }
      PsiJavaCodeReferenceElement importReference = importStaticStatement.getImportReference();
      if (importReference == null) {
        continue;
      }
      PsiElement qualifier = importReference.getQualifier();
      if (qualifier == null) {
        continue;
      }
      String qualifierText = qualifier.getText();
      if (!qualifierClass.equals(qualifierText)) {
        return true;
      }
    }
    return false;
  }

  public static boolean hasOnDemandImportConflict(String fqName, PsiJavaFile file) {
    return hasOnDemandImportConflict(fqName, file, false);
  }

  /**
   * @param strict if strict is true this method checks if the conflicting
   *               class which is imported is actually used in the file. If it isn't the
   *               on demand import can be overridden with an exact import for the fqName
   *               without breaking stuff.
   */
  private static boolean hasOnDemandImportConflict(String fqName, PsiJavaFile file, boolean strict) {
    PsiImportList imports = file.getImportList();
    if (imports == null) {
      return false;
    }
    PsiImportStatement[] importStatements = imports.getImportStatements();
    String shortName = ClassUtil.extractClassName(fqName);
    String packageName = ClassUtil.extractPackageName(fqName);
    for (PsiImportStatement importStatement : importStatements) {
      if (!importStatement.isOnDemand()) {
        continue;
      }
      PsiJavaCodeReferenceElement importReference = importStatement.getImportReference();
      if (importReference == null) {
        continue;
      }
      String packageText = importReference.getText();
      if (packageText.equals(packageName)) {
        continue;
      }
      PsiElement element = importReference.resolve();
      if (element == null || !(element instanceof PsiJavaPackage)) {
        continue;
      }
      PsiJavaPackage aPackage = (PsiJavaPackage) element;
      PsiClass[] classes = aPackage.getClasses();
      for (PsiClass aClass : classes) {
        String className = aClass.getName();
        if (!shortName.equals(className)) {
          continue;
        }
        if (!strict) {
          return true;
        }
        String qualifiedClassName = aClass.getQualifiedName();
        if (qualifiedClassName == null || fqName.equals(qualifiedClassName)) {
          continue;
        }
        return containsConflictingReference(file, qualifiedClassName);
      }
    }
    return hasJavaLangImportConflict(fqName, file);
  }

  private static boolean hasOnDemandImportStaticConflict(String fqName, String memberName, PsiElement context) {
    return hasOnDemandImportStaticConflict(fqName, memberName, context, false);
  }

  private static boolean hasOnDemandImportStaticConflict(String fqName, String memberName, PsiElement context, boolean strict) {
    PsiFile file = context.getContainingFile();
    if (!(file instanceof PsiJavaFile)) {
      return false;
    }
    PsiJavaFile javaFile = (PsiJavaFile) file;
    PsiImportList importList = javaFile.getImportList();
    if (importList == null) {
      return false;
    }
    PsiImportStaticStatement[] importStaticStatements = importList.getImportStaticStatements();
    for (PsiImportStaticStatement importStaticStatement : importStaticStatements) {
      if (!importStaticStatement.isOnDemand()) {
        continue;
      }
      PsiClass targetClass = importStaticStatement.resolveTargetClass();
      if (targetClass == null) {
        continue;
      }
      String name = targetClass.getQualifiedName();
      if (fqName.equals(name)) {
        continue;
      }
      PsiField field = targetClass.findFieldByName(memberName, true);
      if (field != null && (!strict || memberReferenced(field, javaFile))) {
        return true;
      }
      PsiMethod[] methods = targetClass.findMethodsByName(memberName, true);
      if (methods.length > 0 && (!strict || membersReferenced(methods, javaFile))) {
        return true;
      }
    }
    return false;
  }

  /**
   * Checks if there is an on-demand import conflict between the fully qualified name (fqName)
   * and the specified import statements in the given Java file.
   *
   * @param javaFile the Java file to check for import conflicts.
   * @param importStatements the list of import statements to check against.
   * @param fqName the fully qualified name to check for conflicts.
   * @param checkOnDemand check conflicts for all on-demand statements, excluding module import statements.
   * @param checkModules check conflicts for module imports.
   * @return true if there is an on-demand import conflict, false otherwise.
   */
  public static boolean hasOnDemandImportConflictWithImports(PsiJavaFile javaFile,
                                                             Collection<? extends PsiImportStatementBase> importStatements,
                                                             String fqName,
                                                             boolean checkOnDemand,
                                                             boolean checkModules) {
    return hasOnDemandImportConflictWithImports(javaFile, importStatements, fqName, false, checkOnDemand, checkModules) == ThreeState.YES;
  }

  private static ThreeState hasOnDemandImportConflictWithImports(PsiJavaFile javaFile,
                                                                 Collection<? extends PsiImportStatementBase> importStatements,
                                                                 String fqName,
                                                                 boolean strict,
                                                                 boolean checkOnDemand,
                                                                 boolean checkModules) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String shortName = ClassUtil.extractClassName(fqName);
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String packageName = ClassUtil.extractPackageName(fqName);
    PsiClass importedClass = JavaPsiFacade.getInstance(javaFile.getProject()).findClass(packageName, javaFile.getResolveScope());
    for ( PsiImportStatementBase importStatement : importStatements) {
      if (!importStatement.isOnDemand()) {
        continue;
      }
      if (checkModules && importStatement instanceof PsiImportModuleStatement moduleStatement) {
        //can't process, let's assume that we have conflict because it is safe
        if (DumbService.isDumb(javaFile.getProject())) return ThreeState.YES;
        Ref<Boolean> result = Ref.create();
        PsiJavaModule module = moduleStatement.resolveTargetModule();
        if (module == null) return ThreeState.UNSURE;
        JavaModuleGraphUtil.JavaModuleScope scope = JavaModuleGraphUtil.JavaModuleScope.moduleWithTransitiveScope(module);
        if (scope == null) return ThreeState.UNSURE;
        PsiShortNamesCache.getInstance(javaFile.getProject()).processClassesWithName(shortName, currentClass -> {
          if (!currentClass.hasModifierProperty(PsiModifier.PUBLIC)) return true;
          if (currentClass.getContainingClass() != null) return true;
          String qualifiedName = currentClass.getQualifiedName();
          if (qualifiedName == null) return true;
          String currentPackage = ClassUtil.extractPackageName(qualifiedName);
          if (currentPackage == null) return true;
          if (currentPackage.equals(packageName)) return true;
          PsiPackageAccessibilityStatement aPackage = moduleStatement.findImportedPackage(currentPackage);
          if (aPackage == null || aPackage.getPackageReference() == null) return true;
          PsiElement resolvedPackage = aPackage.getPackageReference().resolve();
          if (resolvedPackage instanceof PsiJavaPackage currentResolvedPackage) {
            ThreeState state = hasOnDemandImportConflictInPackage(currentResolvedPackage, shortName, javaFile, fqName, strict);
            if (state != ThreeState.UNSURE) {
              result.set(state.toBoolean());
              return false;
            }
          }
          return true;
        }, scope, null);
        if (result.get() != null) return ThreeState.fromBoolean(result.get());
      }
      if (!checkOnDemand) continue;
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiJavaCodeReferenceElement importReference = importStatement.getImportReference();
      if (importReference == null) {
        continue;
      }
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String packageText = importReference.getText();
      if (packageText.equals(packageName)) {
        continue;
      }
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiElement element = importReference.resolve();
      if (element instanceof PsiJavaPackage aPackage) {
        ThreeState state = hasOnDemandImportConflictInPackage(aPackage, shortName, javaFile, fqName, strict);
        if (state != ThreeState.UNSURE) return state;
      }
      else if (element instanceof PsiClass aClass) {
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiClass innerClass = aClass.findInnerClassByName(shortName, true);
        if (importStatement instanceof PsiImportStatement) {
          if (innerClass != null && PsiUtil.isAccessible(innerClass, javaFile, null)) {
            //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String qualifiedName = innerClass.getQualifiedName();
            if (!fqName.equals(qualifiedName) && (!strict || containsConflictingReference(javaFile, qualifiedName))) {
              return ThreeState.YES;
            }
          }
        }
        else {
          if (innerClass != null && PsiUtil.isAccessible(innerClass, javaFile, null) &&
              innerClass.hasModifierProperty(PsiModifier.STATIC)) {
            //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String qualifiedName = innerClass.getQualifiedName();
            if (!fqName.equals(qualifiedName) && (!strict || memberReferenced(innerClass, javaFile))) {
              return ThreeState.YES;
            }
          }
          //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiField field = aClass.findFieldByName(shortName, true);
          if (field != null && PsiUtil.isAccessible(field, javaFile, null) && field.hasModifierProperty(PsiModifier.STATIC)) {
            //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiClass containingClass = field.getContainingClass();
            if (containingClass == null) {
              continue;
            }
            //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String qualifiedName = containingClass.getQualifiedName() + '.' + field.getName();
            if (!fqName.equals(qualifiedName) && (!strict || memberReferenced(field, javaFile))) {
              return ThreeState.YES;
            }
          }
          //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiMethod[] methods = aClass.findMethodsByName(shortName, true);
          for (PsiMethod method : methods) {
            if (!PsiUtil.isAccessible(method, javaFile, null) || !method.hasModifierProperty(PsiModifier.STATIC)) {
              continue;
            }
            //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiClass containingClass = method.getContainingClass();
            if (containingClass == null) {
              continue;
            }
            //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String qualifiedName = containingClass.getQualifiedName() + '.' + method.getName();
            boolean theSameMethod = fqName.equals(qualifiedName)
                                    ||
                                    //can reference through inheritances
                                    (!containingClass.isInterface() && importedClass != null &&
                                     importedClass.isInheritor(containingClass, true));
            if (theSameMethod) {
              break;
            }
            if (!strict || memberReferenced(method, javaFile)) {
              return ThreeState.YES;
            }
          }
        }
      }
    }
    return ThreeState.UNSURE;
  }

  private static ThreeState hasOnDemandImportConflictInPackage(PsiJavaPackage aPackage,
                                                               String shortName,
                                                               PsiFile containingFile,
                                                               String fqName,
                                                               boolean strict) {
    if (!strict) {
      if (aPackage.findClassByShortName(shortName, containingFile.getResolveScope()).length > 0) {
        return ThreeState.YES;
      }
    }
    else {
      //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiClass[] classes = aPackage.findClassByShortName(shortName, containingFile.getResolveScope());
      for ( PsiClass aClass : classes) {
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String qualifiedClassName = aClass.getQualifiedName();
        if (qualifiedClassName == null || fqName.equals(qualifiedClassName)) {
          return ThreeState.UNSURE;
        }
        return ThreeState.fromBoolean(containsConflictingReference(containingFile, qualifiedClassName));
      }
    }
    return ThreeState.UNSURE;
  }

  public static boolean hasDefaultImportConflict(String fqName, PsiJavaFile file) {
    String shortName = ClassUtil.extractClassName(fqName);
    String packageName = ClassUtil.extractPackageName(fqName);
    String filePackageName = file.getPackageName();
    if (filePackageName.equals(packageName)) {
      return false;
    }
    Project project = file.getProject();
    JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(project);
    PsiJavaPackage filePackage = psiFacade.findPackage(filePackageName);
    if (filePackage == null) {
      return false;
    }
    PsiClass[] classes = filePackage.getClasses();
    for (PsiClass aClass : classes) {
      String className = aClass.getName();
      if (shortName.equals(className)) {
        return true;
      }
    }
    return false;
  }

  public static boolean hasJavaLangImportConflict(String fqName, PsiJavaFile file) {
    String shortName = ClassUtil.extractClassName(fqName);
    String packageName = ClassUtil.extractPackageName(fqName);
    if (HardcodedMethodConstants.JAVA_LANG.equals(packageName)) {
      return false;
    }
    Project project = file.getProject();
    JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(project);
    PsiJavaPackage javaLangPackage = psiFacade.findPackage(HardcodedMethodConstants.JAVA_LANG);
    if (javaLangPackage == null) {
      return false;
    }
    PsiClass[] classes = javaLangPackage.getClasses();
    for (PsiClass aClass : classes) {
      String className = aClass.getName();
      if (shortName.equals(className)) {
        return true;
      }
    }
    return false;
  }

  private static boolean containsConflictingClass(String fqName, PsiJavaFile file) {
    PsiClass[] classes = file.getClasses();
    for (PsiClass aClass : classes) {
      if (containsConflictingInnerClass(fqName, aClass)) {
        return true;
      }
    }
    return false;
  }

  /**
   * ImportUtils currently checks all inner classes, even those that are
   * contained in inner classes themselves, because it doesn't know the
   * location of the original fully qualified reference. It should really only
   * check if the containing class of the fully qualified reference has any
   * conflicting inner classes.
   */
  private static boolean containsConflictingInnerClass(String fqName, PsiClass aClass) {
    String shortName = ClassUtil.extractClassName(fqName);
    if (shortName.equals(aClass.getName()) && !fqName.equals(aClass.getQualifiedName())) {
      return true;
    }
    PsiClass[] classes = aClass.getInnerClasses();
    for (PsiClass innerClass : classes) {
      if (containsConflictingInnerClass(fqName, innerClass)) {
        return true;
      }
    }
    return false;
  }

  public static boolean addStaticImport(String qualifierClass, String memberName, PsiElement context) {
    if (!nameCanBeStaticallyImported(qualifierClass, memberName, context)) {
      return false;
    }
    PsiClass containingClass = PsiTreeUtil.getParentOfType(context, PsiClass.class);
    if (InheritanceUtil.isInheritor(containingClass, qualifierClass)) {
      return true;
    }
    PsiFile psiFile = context.getContainingFile();
    if (!(psiFile instanceof PsiJavaFile)) {
      return false;
    }
    PsiJavaFile javaFile = (PsiJavaFile) psiFile;
    PsiImportList importList = javaFile.getImportList();
    if (importList == null) {
      return false;
    }
    PsiImportStatementBase existingImportStatement = importList.findSingleImportStatement(memberName);
    if (existingImportStatement != null) {
      return false;
    }
    PsiImportStaticStatement onDemandImportStatement = findOnDemandImportStaticStatement(importList, qualifierClass);
    if (onDemandImportStatement != null && !hasOnDemandImportStaticConflict(qualifierClass, memberName, context)) {
      return true;
    }
    Project project = context.getProject();
    GlobalSearchScope scope = context.getResolveScope();
    JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(project);
    PsiClass aClass = psiFacade.findClass(qualifierClass, scope);
    if (aClass == null) {
      return false;
    }
    String qualifiedName = aClass.getQualifiedName();
    if (qualifiedName == null) {
      return false;
    }
    List<PsiImportStaticStatement> imports = getMatchingImports(importList, qualifiedName);
    JavaCodeStyleSettings codeStyleSettings = CodeStyleSettingsManager.getSettings(project).getCustomSettings(JavaCodeStyleSettings.class);
    PsiElementFactory elementFactory = psiFacade.getElementFactory();
    if (imports.size() < codeStyleSettings.NAMES_COUNT_TO_USE_IMPORT_ON_DEMAND) {
      importList.add(elementFactory.createImportStaticStatement(aClass, memberName));
    } else {
      for (PsiImportStaticStatement importStatement : imports) {
        importStatement.delete();
      }
      importList.add(elementFactory.createImportStaticStatement(aClass, "*"));
    }
    return true;
  }

  @Nullable
  private static PsiImportStaticStatement findOnDemandImportStaticStatement(PsiImportList importList, String qualifierClass) {
    PsiImportStaticStatement[] importStaticStatements = importList.getImportStaticStatements();
    for (PsiImportStaticStatement importStaticStatement : importStaticStatements) {
      if (!importStaticStatement.isOnDemand()) {
        continue;
      }
      PsiJavaCodeReferenceElement importReference = importStaticStatement.getImportReference();
      if (importReference == null) {
        continue;
      }
      String text = importReference.getText();
      if (qualifierClass.equals(text)) {
        return importStaticStatement;
      }
    }
    return null;
  }

  private static List<PsiImportStaticStatement> getMatchingImports(PsiImportList importList, String className) {
    List<PsiImportStaticStatement> imports = new ArrayList();
    for (PsiImportStaticStatement staticStatement : importList.getImportStaticStatements()) {
      PsiClass psiClass = staticStatement.resolveTargetClass();
      if (psiClass == null) {
        continue;
      }
      if (!className.equals(psiClass.getQualifiedName())) {
        continue;
      }
      imports.add(staticStatement);
    }
    return imports;
  }

  public static boolean isStaticallyImported(PsiMember member, PsiElement context) {
    PsiClass memberClass = member.getContainingClass();
    if (memberClass == null) {
      return false;
    }
    PsiClass containingClass = PsiTreeUtil.getParentOfType(context, PsiClass.class);
    if (InheritanceUtil.isInheritorOrSelf(containingClass, memberClass, true)) {
      return false;
    }
    PsiFile psiFile = context.getContainingFile();
    if (!(psiFile instanceof PsiJavaFile)) {
      return false;
    }
    PsiJavaFile javaFile = (PsiJavaFile) psiFile;
    PsiImportList importList = javaFile.getImportList();
    if (importList == null) {
      return false;
    }
    String memberName = member.getName();
    if (memberName == null) {
      return false;
    }
    PsiImportStatementBase existingImportStatement = importList.findSingleImportStatement(memberName);
    if (existingImportStatement instanceof PsiImportStaticStatement) {
      PsiClass importClass = ((PsiImportStaticStatement) existingImportStatement).resolveTargetClass();
      if (InheritanceUtil.isInheritorOrSelf(importClass, memberClass, true)) {
        return true;
      }
    }
    String memberClassName = memberClass.getQualifiedName();
    if (memberClassName == null) {
      return false;
    }
    PsiImportStaticStatement onDemandImportStatement = findOnDemandImportStaticStatement(importList, memberClassName);
    if (onDemandImportStatement != null) {
      if (!hasOnDemandImportStaticConflict(memberClassName, memberName, context)) {
        return true;
      }
    }
    return false;
  }

  private static boolean memberReferenced(PsiMember member, PsiElement context) {
    MemberReferenceVisitor visitor = new MemberReferenceVisitor(member);
    context.accept(visitor);
    return visitor.isReferenceFound();
  }

  private static boolean membersReferenced(PsiMember[] members, PsiElement context) {
    MemberReferenceVisitor visitor = new MemberReferenceVisitor(members);
    context.accept(visitor);
    return visitor.isReferenceFound();
  }

  private static class MemberReferenceVisitor extends JavaRecursiveElementVisitor {

    private final PsiMember[] members;
    private boolean referenceFound = false;

    public MemberReferenceVisitor(PsiMember member) {
      members = new PsiMember[]{member};
    }

    public MemberReferenceVisitor(PsiMember[] members) {
      this.members = members;
    }

    @Override
    public void visitReferenceElement(PsiJavaCodeReferenceElement reference) {
      if (referenceFound) {
        return;
      }
      super.visitReferenceElement(reference);
      if (reference.isQualified()) {
        return;
      }
      PsiElement target = reference.resolve();
      for (PsiMember member : members) {
        if (member.equals(target)) {
          referenceFound = true;
          return;
        }
      }
    }

    public boolean isReferenceFound() {
      return referenceFound;
    }
  }

  public static boolean isAlreadyStaticallyImported(PsiJavaCodeReferenceElement reference) {
    if (reference instanceof PsiMethodReferenceExpression) {
      return false;
    }
    PsiJavaCodeReferenceElement qualifier = ObjectUtil.tryCast(reference.getQualifier(), PsiJavaCodeReferenceElement.class);
    if (qualifier == null) {
      return false;
    }
    if (PsiTreeUtil.getParentOfType(reference, PsiImportStatementBase.class) != null) {
      return false;
    }
    if (GenericsUtil.isGenericReference(reference, qualifier)) {
      return false;
    }
    PsiMember member = ObjectUtil.tryCast(reference.resolve(), PsiMember.class);
    if (member == null) {
      return false;
    }
    if (!(qualifier.resolve() instanceof PsiClass)) {
      return false;
    }
    return isStaticallyImported(member, reference) && isReferenceCorrectWithoutQualifier(reference, member);
  }

  private static boolean isReferenceCorrectWithoutQualifier(PsiJavaCodeReferenceElement reference, PsiMember member) {
    String referenceName = reference.getReferenceName();
    if (referenceName == null) {
      return false;
    }
    Project project = reference.getProject();
    JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(project);
    PsiResolveHelper resolveHelper = psiFacade.getResolveHelper();
    PsiElement newTarget = null;
    if (member instanceof PsiMethod) {
      PsiMethodCallExpression methodCallExpression = (PsiMethodCallExpression) reference.getParent().copy();
      PsiElement qualifier = methodCallExpression.getMethodExpression().getQualifier();
      assert qualifier != null;
      qualifier.delete();
      newTarget = methodCallExpression.resolveMethod();
    } else if (member instanceof PsiField) {
      newTarget = resolveHelper.resolveAccessibleReferencedVariable(referenceName, reference);
    } else if (member instanceof PsiClass) {
      newTarget = resolveHelper.resolveReferencedClass(referenceName, reference);
    }
    return member.equals(newTarget);
  }

  /**
   * @return true, if the element contains a reference to a different class than fullyQualifiedName but which has the same class name
   */
  public static boolean containsConflictingReference(PsiElement element, String fullyQualifiedName) {
    ConflictingClassReferenceVisitor visitor = new ConflictingClassReferenceVisitor(fullyQualifiedName);
    element.accept(visitor);
    return visitor.isConflictingReferenceFound();
  }

  private static class ConflictingClassReferenceVisitor extends JavaRecursiveElementVisitor {

    private final String name;
    private final String fullyQualifiedName;
    private boolean referenceFound = false;

    private ConflictingClassReferenceVisitor(String fullyQualifiedName) {
      name = ClassUtil.extractClassName(fullyQualifiedName);
      this.fullyQualifiedName = fullyQualifiedName;
    }

    @Override
    public void visitReferenceElement(PsiJavaCodeReferenceElement reference) {
      super.visitReferenceElement(reference);
      if (referenceFound) {
        return;
      }
      String text = StringUtils.stripAngleBrackets(reference.getText());
      if (text.indexOf((int) '.') >= 0 || !name.equals(text)) {
        return;
      }
      PsiElement element = reference.resolve();
      if (!(element instanceof PsiClass) || element instanceof PsiTypeParameter) {
        return;
      }
      PsiClass aClass = (PsiClass) element;
      String testClassName = aClass.getName();
      String testClassQualifiedName = aClass.getQualifiedName();
      if (testClassQualifiedName == null || testClassName == null ||
          testClassQualifiedName.equals(fullyQualifiedName) || !testClassName.equals(name)) {
        return;
      }
      referenceFound = true;
    }

    public boolean isConflictingReferenceFound() {
      return referenceFound;
    }
  }
}