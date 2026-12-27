// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package com.intellij.java.impl.psi.impl.source.codeStyle;

import com.intellij.java.analysis.impl.codeInsight.daemon.impl.analysis.HighlightVisitorImpl;
import com.intellij.java.impl.ig.psiutils.ImportUtils;
import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import com.intellij.java.impl.psi.impl.source.resolve.reference.impl.providers.JavaClassReference;
import com.intellij.java.impl.psi.impl.source.tree.JavaJspElementType;
import com.intellij.java.language.JavaFeature;
import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.impl.psi.util.ImportsUtil;
import com.intellij.java.language.codeInsight.ImportFilter;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.impl.psi.impl.source.PsiImportListImpl;
import com.intellij.java.language.impl.psi.impl.source.PsiJavaCodeReferenceElementImpl;
import com.intellij.java.language.impl.psi.impl.source.resolve.ResolveClassUtil;
import com.intellij.java.language.impl.psi.impl.source.tree.ElementType;
import com.intellij.java.language.psi.PsiElementFactory;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.ClassUtil;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.language.ast.ASTNode;
import consulo.language.ast.IElementType;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.codeStyle.PackageEntry;
import consulo.language.codeStyle.PackageEntryTable;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.impl.psi.SourceTreeToPsiMap;
import consulo.language.psi.*;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.scope.LocalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.MultiMap;
import consulo.util.collection.primitive.objects.ObjectIntMap;
import consulo.util.collection.primitive.objects.ObjectMaps;
import consulo.util.lang.Comparing;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;

import org.jspecify.annotations.Nullable;
import java.util.*;
import java.util.function.ObjIntConsumer;
import java.util.stream.Collectors;

import static java.util.stream.Collectors.toSet;

public class ImportHelper {
  private static final Logger LOG = Logger.getInstance(ImportHelper.class);

  private final CodeStyleValues mySettings;
  private static final String JAVA_LANG_PACKAGE = "java.lang";

  public ImportHelper(CodeStyleValues settings) {
    mySettings = settings;
  }

  // null means no need to replace the import list because they are the same
  @Nullable
  PsiImportList prepareOptimizeImportsResult(PsiJavaFile file) {
    PsiImportList oldList = file.getImportList();
    if (oldList == null) {
      return null;
    }

    // Java parser works in a way that comments may be included to the import list, e.g.:
    //     import a;
    //     /* comment */
    //     import b;
    // We want to preserve those comments then.
    List<PsiElement> nonImports = new ArrayList<>();
    // Note: this array may contain "<packageOrClassName>.*" for unresolved imports!
    List<Pair<String, Boolean>> names = new ArrayList<>(collectNamesToImport(file, nonImports));
    Collections.sort(names, Comparator.comparing(o -> o.getFirst()));

    SortedImportItems items = sortItemsWithModulesAccordingToSettings(names, mySettings);
    List<Pair<String, Boolean>> resultList = items.imports();
    int moduleIndex = items.moduleIndex();

    Map<String, Boolean> classesOrPackagesToImportOnDemand = new HashMap<>();
    List<PsiImportModuleStatement> previousModuleStatements = collectModuleImports(file, mySettings);
    Map<String, PsiImportModuleStatement> moduleStatementMap = collectNamesImportedByModules(file, previousModuleStatements, resultList);
    collectOnDemandImports(resultList, mySettings, classesOrPackagesToImportOnDemand, moduleStatementMap);

    MultiMap<String, String> conflictingMemberNames = new MultiMap<>();
    for (Pair<String, Boolean> pair : resultList) {
      if (pair.second) {
        conflictingMemberNames.putValue(StringUtil.getShortName(pair.first), StringUtil.getPackageName(pair.first));
      }
    }

    for (String methodName : conflictingMemberNames.keySet()) {
      Collection<String> collection = conflictingMemberNames.get(methodName);
      if (!classesOrPackagesToImportOnDemand.keySet().containsAll(collection)) {
        for (String name : collection) {
          classesOrPackagesToImportOnDemand.remove(name);
        }
      }
    }

    ImportUtils.ImplicitImportChecker checker = ImportUtils.createImplicitImportChecker(file);
    Set<String> classesToUseSingle = findSingleImports(file, resultList, classesOrPackagesToImportOnDemand.keySet(),
                                                       moduleStatementMap.keySet(), checker);

    Collection<PsiImportModuleStatement> moduleImports =
      mySettings.get(JavaCodeStyle.DELETE_UNUSED_MODULE_IMPORTS) ? moduleStatementMap.values() : previousModuleStatements;

    Set<String> toReimport = calculateOnDemandImportConflicts(file, classesOrPackagesToImportOnDemand, moduleImports,
                                                              moduleStatementMap.keySet());
    classesToUseSingle.addAll(toReimport);

    deleteOnDemandIfAllIsSingle(classesOrPackagesToImportOnDemand, resultList, classesToUseSingle, checker);

    try {
      boolean onDemandFirst = mySettings.get(JavaCodeStyle.LAYOUT_ON_DEMAND_IMPORT_FROM_SAME_PACKAGE_FIRST);
      StringBuilder text = buildImportListText(resultList, classesOrPackagesToImportOnDemand.keySet(), classesToUseSingle,
                                               checker, moduleStatementMap, previousModuleStatements, onDemandFirst, moduleIndex);
      for (PsiElement nonImport : nonImports) {
        text.append("\n").append(nonImport.getText());
      }
      String ext = JavaFileType.INSTANCE.getDefaultExtension();
      PsiFileFactory factory = PsiFileFactory.getInstance(file.getProject());
      PsiJavaFile dummyFile = (PsiJavaFile) factory.createFileFromText("_Dummy_." + ext, JavaFileType.INSTANCE, text);
      CodeStyleManager codeStyleManager = CodeStyleManager.getInstance(file.getProject());
      codeStyleManager.reformat(dummyFile);

      PsiImportList newImportList = dummyFile.getImportList();
      assert newImportList != null : dummyFile.getText();
      PsiImportList result = (PsiImportList) newImportList.copy();
      // the layout alone tells the blank lines, extra ones have to go then. A list of another PSI has no text of its own to compare
      boolean layoutWins = oldList instanceof PsiImportListImpl
        && !mySettings.get(JavaCodeStyle.KEEP_BLANK_LINES_BETWEEN_IMPORTS)
        && PsiTreeUtil.getChildOfType(oldList, PsiComment.class) == null;
      if (oldList.isReplaceEquivalent(result) && (!layoutWins || oldList.textMatches(result))) {
        return null;
      }
      if (!nonImports.isEmpty()) {
        PsiElement firstPrevious = newImportList.getPrevSibling();
        while (firstPrevious != null && firstPrevious.getPrevSibling() != null) {
          firstPrevious = firstPrevious.getPrevSibling();
        }
        for (PsiElement element = firstPrevious; element != null && element != newImportList; element = element.getNextSibling()) {
          result.add(element.copy());
        }
        for (PsiElement element = newImportList.getNextSibling(); element != null; element = element.getNextSibling()) {
          result.add(element.copy());
        }
      }
      return result;
    } catch (IncorrectOperationException e) {
      LOG.error(e);
      return null;
    }
  }

  public static void collectOnDemandImports(List<Pair<String, Boolean>> resultList,
                                            CodeStyleValues settings,
                                            Map<String, Boolean> outClassesOrPackagesToImportOnDemand,
                                            Map<String, PsiImportModuleStatement> moduleStatementMap) {
    ObjectIntMap<String> packageToCountMap = ObjectMaps.newObjectIntHashMap();
    ObjectIntMap<String> classToCountMap = ObjectMaps.newObjectIntHashMap();
    for (Pair<String, Boolean> pair : resultList) {
      String name = pair.getFirst();
      Boolean isStatic = pair.getSecond();
      if (!isStatic && moduleStatementMap.containsKey(name)) {
        continue;
      }
      String packageOrClassName = getPackageOrClassName(name);
      if (packageOrClassName.isEmpty()) {
        continue;
      }
      if (isStatic) {
        int count = classToCountMap.getInt(packageOrClassName);
        classToCountMap.putInt(packageOrClassName, count + 1);
      } else {
        int count = packageToCountMap.getInt(packageOrClassName);
        packageToCountMap.putInt(packageOrClassName, count + 1);
      }
    }


    class MyVisitorProcedure implements ObjIntConsumer<String> {
      private final boolean myIsVisitingPackages;

      private MyVisitorProcedure(boolean isVisitingPackages) {
        myIsVisitingPackages = isVisitingPackages;
      }

      @Override
      public void accept(String packageOrClassName, int count) {
        if (isToUseImportOnDemand(packageOrClassName, count, !myIsVisitingPackages, settings)) {
          boolean isStatic = !myIsVisitingPackages;
          outClassesOrPackagesToImportOnDemand.put(packageOrClassName, isStatic);
        }
      }
    }
    classToCountMap.forEach(new MyVisitorProcedure(false));
    packageToCountMap.forEach(new MyVisitorProcedure(true));
  }

  public static List<Pair<String, Boolean>> sortItemsAccordingToSettings(List<Pair<String, Boolean>> names, CodeStyleValues settings) {
    return sortItemsWithModulesAccordingToSettings(names, settings).imports();
  }

  /**
   * @param moduleIndex the index of the import the ones of modules go before
   */
  private record SortedImportItems(List<Pair<String, Boolean>> imports, int moduleIndex) {
  }

  private static SortedImportItems sortItemsWithModulesAccordingToSettings(List<Pair<String, Boolean>> names, CodeStyleValues settings) {
    int[] entryForName = ArrayUtil.newIntArray(names.size());
    PackageEntry[] entries = settings.get(JavaCodeStyle.IMPORT_LAYOUT_TABLE).getEntries();
    boolean staticSeparately = settings.get(JavaCodeStyle.LAYOUT_STATIC_IMPORTS_SEPARATELY);
    int moduleEntryIndex = findEntryIndex("", false, true, entries);
    for (int i = 0; i < names.size(); i++) {
      Pair<String, Boolean> pair = names.get(i);
      String packageName = pair.getFirst();
      Boolean isStatic = pair.getSecond();
      entryForName[i] = findEntryIndex(packageName, staticSeparately && isStatic, false, entries);
    }

    List<Pair<String, Boolean>> resultList = new ArrayList<>(names.size());
    int moduleIndex = 0;
    for (int i = 0; i < entries.length; i++) {
      if (i == moduleEntryIndex) {
        moduleIndex = resultList.size();
        continue;
      }
      for (int j = 0; j < names.size(); j++) {
        if (entryForName[j] == i) {
          resultList.add(names.get(j));
          names.set(j, null);
        }
      }
    }
    for (Pair<String, Boolean> name : names) {
      if (name != null) {
        resultList.add(name);
      }
    }
    return new SortedImportItems(resultList, moduleIndex);
  }

  private static Set<String> findSingleImports(PsiJavaFile file,
                                               Collection<Pair<String, Boolean>> names,
                                               Set<String> onDemandImports,
                                               Set<String> namesImportedByModuleStatements,
                                               ImportUtils.ImplicitImportChecker checker) {
    GlobalSearchScope resolveScope = file.getResolveScope();
    String thisPackageName = file.getPackageName();
    PsiManager manager = file.getManager();
    JavaPsiFacade facade = JavaPsiFacade.getInstance(manager.getProject());

    List<String> onDemandImportsList = new ArrayList<>(onDemandImports);
    List<PsiClass> onDemandElements = onDemandImportsList.stream().map(onDemandName -> facade.findClass(onDemandName, resolveScope)).collect(Collectors.toList());
    Set<String> namesToUseSingle = new HashSet<>();
    for (Pair<String, Boolean> pair : names) {
      String name = pair.getFirst();
      Boolean isStatic = pair.getSecond();
      String prefix = getPackageOrClassName(name);
      if (prefix.isEmpty()) {
        continue;
      }
      boolean isImplicitlyImported = checker.isImplicitlyImported(name, isStatic);
      if (!onDemandImports.contains(prefix) && !isImplicitlyImported && !namesImportedByModuleStatements.contains(name)) {
        continue;
      }
      String shortName = PsiNameHelper.getShortClassName(name);

      String thisPackageClass = !thisPackageName.isEmpty() ? thisPackageName + "." + shortName : shortName;
      if (JavaPsiFacade.getInstance(manager.getProject()).findClass(thisPackageClass, resolveScope) != null) {
        namesToUseSingle.add(name);
        continue;
      }
      if (!isImplicitlyImported) {
        String langPackageClass = JAVA_LANG_PACKAGE + "." + shortName; //TODO : JSP!
        if (facade.findClass(langPackageClass, resolveScope) != null) {
          namesToUseSingle.add(name);
          continue;
        }
      }
      PsiResolveHelper resolveHelper = facade.getResolveHelper();

      for (int i = 0; i < onDemandImportsList.size(); i++) {
        String onDemandName = onDemandImportsList.get(i);
        if (prefix.equals(onDemandName)) {
          continue;
        }
        if (isStatic) {
          PsiClass aClass = onDemandElements.get(i);
          if (aClass != null) {
            PsiField field = aClass.findFieldByName(shortName, true);
            if (field != null && field.hasModifierProperty(PsiModifier.STATIC) && resolveHelper.isAccessible(field, file, null)) {
              namesToUseSingle.add(name);
            } else {
              PsiClass inner = aClass.findInnerClassByName(shortName, true);
              if (inner != null && inner.hasModifierProperty(PsiModifier.STATIC) && resolveHelper.isAccessible(inner, file, null)) {
                namesToUseSingle.add(name);
              } else {
                PsiMethod[] methods = aClass.findMethodsByName(shortName, true);
                for (PsiMethod method : methods) {
                  PsiClass containingClass = method.getContainingClass();
                  if (containingClass == null) {
                    continue;
                  }
                  if (method.hasModifierProperty(PsiModifier.STATIC) &&
                      resolveHelper.isAccessible(method, file, null) &&
                      !prefix.equals(containingClass.getQualifiedName())) {
                    namesToUseSingle.add(name);
                  }
                }
              }
            }
          }
        } else {
          PsiClass aClass = facade.findClass(onDemandName + "." + shortName, resolveScope);
          if (aClass != null) {
            namesToUseSingle.add(name);
          }
        }
      }
    }

    return namesToUseSingle;
  }

  private static Set<String> calculateOnDemandImportConflicts(PsiJavaFile file,
                                                              Map<String, Boolean> onDemandImports,
                                                              Collection<PsiImportModuleStatement> usedModuleStatements,
                                                              Set<String> namesImportedByModuleStatements) {
    if (file instanceof PsiCompiledElement) {
      return Collections.emptySet();
    }
    List<PsiImportStatementBase> implicitImports = ImportsUtil.getAllImplicitImports(file);
    List<PsiImportModuleStatement> moduleImports =
      new ArrayList<>(ContainerUtil.filterIsInstance(implicitImports, PsiImportModuleStatement.class));
    moduleImports.addAll(usedModuleStatements);

    List<String> onDemands =
      implicitImports.stream()
        .filter(implicit -> implicit.isOnDemand() &&
                            !(implicit instanceof PsiImportModuleStatement) && implicit.getImportReference() != null)
        .map(t -> t.getImportReference().getQualifiedName())
        .collect(Collectors.toCollection(ArrayList::new));
    for (String onDemand : onDemandImports.keySet()) {
      if (!onDemands.contains(onDemand)) {
        onDemands.add(onDemand);
      }
    }
    if (moduleImports.isEmpty() && onDemands.size() < 2) {
      return Collections.emptySet();
    }

    // if we have classes x.A, x.B and there is an "import x.*" then classNames = {"x" -> ("A", "B")}
    GlobalSearchScope resolveScope = file.getResolveScope();
    Map<String, Set<String>> classNames = new HashMap<>();
    JavaPsiFacade facade = JavaPsiFacade.getInstance(file.getProject());
    for (int i = onDemands.size() - 1; i >= 0; i--) {
      String onDemand = onDemands.get(i);
      PsiJavaPackage aPackage = facade.findPackage(onDemand);
      boolean isStatic = ObjectUtil.notNull(onDemandImports.get(onDemand), Boolean.FALSE);
      PsiClass aClass;
      if (aPackage != null) { // import foo.package1.*;
        Set<String> set = Arrays.stream(aPackage.getClasses(resolveScope)).map(PsiClass::getName).collect(toSet());
        classNames.put(onDemand, set);
      }
      else if ((aClass = facade.findClass(onDemand, resolveScope)) != null) {  // import static foo.package1.Class1.*;
        if (isStatic) {
          Set<String> set = Arrays.stream(aClass.getInnerClasses())
            .filter(member -> member.hasModifierProperty(PsiModifier.STATIC))
            .map(PsiMember::getName)
            .collect(toSet());
          classNames.put(onDemand, set);
        }
        else {
          classNames.put(onDemand, Arrays.stream(aClass.getInnerClasses()).map(PsiClass::getName).collect(toSet()));
        }
      }
      else {
        onDemands.remove(i);
      }
    }

    Set<String> conflicts = new HashSet<>();
    for (int i = 0; i < onDemands.size(); i++) {
      String on1 = onDemands.get(i);
      for (int j = i + 1; j < onDemands.size(); j++) {
        String on2 = onDemands.get(j);
        Set<String> intersection = new HashSet<>(classNames.get(on1));
        intersection.retainAll(classNames.get(on2));

        conflicts.addAll(intersection);
      }
    }
    if (moduleImports.isEmpty() && conflicts.isEmpty()) {
      return Collections.emptySet();
    }

    Set<String> result = new HashSet<>();
    String filePackageName = file.getPackageName();
    ImportUtils.ImplicitImportChecker checker = ImportUtils.createImplicitImportChecker(file);
    for (PsiClass aClass : file.getClasses()) {
      // do not visit imports
      aClass.accept(new JavaRecursiveElementVisitor() {
        @Override
        public void visitReferenceElement(PsiJavaCodeReferenceElement reference) {
          super.visitReferenceElement(reference);
          if (reference.getQualifier() != null) {
            return;
          }
          JavaResolveResult resolveResult = reference.advancedResolve(false);
          if (!(resolveResult.getElement() instanceof PsiClass psiClass)) {
            return;
          }
          String qualifiedName = psiClass.getQualifiedName();
          if (qualifiedName == null) {
            return;
          }
          String referencePackageName = StringUtil.getPackageName(qualifiedName);
          String referenceShortName = StringUtil.getShortName(qualifiedName);
          //conflict with packages
          boolean hasConflict = conflicts.contains(psiClass.getName());
          if (!hasConflict) {
            //if it is already imported by on demands, there is no conflict with modules
            if (!(PsiUtil.isAvailable(JavaFeature.PACKAGE_IMPORTS_SHADOW_MODULE_IMPORTS, file) &&
                  classNames.getOrDefault(referencePackageName, Collections.emptySet()).contains(referenceShortName)) ||
                //with PACKAGE_IMPORTS_SHADOW_MODULE_IMPORTS conflicts are possible only between modules, other types of imports should be more important
                namesImportedByModuleStatements.contains(qualifiedName)) {
              hasConflict = !moduleImports.isEmpty() &&
                            ImportUtils.hasOnDemandImportConflictWithImports(file, moduleImports, qualifiedName, false, true);
            }
          }
          if (!hasConflict) {
            return;
          }
          //can be visible by inheritance
          if (!(resolveResult.getCurrentFileResolveScope() instanceof PsiImportStatementBase) &&
              !isImplicitlyImported(psiClass, checker)) {
            return;
          }
          //in the same package or in the same class
          if (PsiTreeUtil.isAncestor(file, psiClass, true) ||
              filePackageName.equals(referencePackageName)) {
            return;
          }
          result.add(qualifiedName);
        }
      });
    }
    return result;
  }

  private StringBuilder buildImportListText(List<Pair<String, Boolean>> imports,
                                            Set<String> packagesOrClassesToImportOnDemand,
                                            Set<String> namesToUseSingle,
                                            ImportUtils.ImplicitImportChecker implicitImportContext,
                                            Map<String, PsiImportModuleStatement> moduleStatementMap,
                                            List<PsiImportModuleStatement> previousModuleStatements,
                                            boolean onDemandImportsFirst,
                                            int moduleIndex) {
    Set<String> importedPackagesOrClasses = new HashSet<>();
    StringBuilder buffer = new StringBuilder();

    Set<PsiImportModuleStatement> usedModuleImports = new HashSet<>();
    int indexModuleString = -1;
    for (int i = 0; i < imports.size(); i++) {
      if (i == moduleIndex) {
        indexModuleString = buffer.length();
      }
      Pair<String, Boolean> importedName = imports.get(i);
      String name = importedName.getFirst();
      boolean isStatic = importedName.getSecond();
      String packageOrClassName = StringUtil.getPackageName(name);
      boolean implicitlyImported = implicitImportContext.isImplicitlyImported(name, isStatic);
      if (!implicitlyImported && packagesOrClassesToImportOnDemand.remove(packageOrClassName)) {
        appendImportStatement(packageOrClassName + ".*", isStatic, buffer);
        importedPackagesOrClasses.add(packageOrClassName);
      }
      if (namesToUseSingle.contains(name)) {
        if (!implicitlyImported && !onDemandImportsFirst && importedPackagesOrClasses.contains(packageOrClassName)) {
          buffer.insert(buffer.lastIndexOf("import "), "import " + (isStatic ? "static " : "") + name + ";\n");
        }
        else {
          appendImportStatement(name, isStatic, buffer);
        }
      }
      else if (!implicitlyImported && !importedPackagesOrClasses.contains(packageOrClassName)) {
        if (!moduleStatementMap.containsKey(name)) {
          appendImportStatement(name, isStatic, buffer);
        }
        else {
          usedModuleImports.add(moduleStatementMap.get(name));
        }
      }
    }

    if (!mySettings.get(JavaCodeStyle.DELETE_UNUSED_MODULE_IMPORTS)) {
      usedModuleImports = new HashSet<>(previousModuleStatements);
    }
    StringBuilder moduleStatements = new StringBuilder();
    usedModuleImports.stream()
      .sorted(Comparator.comparing(m -> {
        PsiJavaModuleReferenceElement reference = m.getModuleReference();
        if (reference == null) return "";
        return reference.getText();
      }))
      .map(m -> m.getText())
      .forEach(importModuleStatement -> {
        moduleStatements.append(importModuleStatement).append("\n");
      });
    if (!moduleStatements.isEmpty()) {
      if (indexModuleString != -1) {
        buffer.insert(indexModuleString, moduleStatements);
      }
      else {
        buffer.append(moduleStatements);
      }
    }

    return buffer;
  }

  private static void appendImportStatement(String name, boolean isStatic, StringBuilder buffer) {
    buffer.append("import ");
    if (isStatic) {
      buffer.append("static ");
    }
    buffer.append(name).append(";\n");
  }

  /**
   * Collects the names of classes that are imported by modules specified implicitly in the given Java file and in the import list.
   *
   * @param file       the Java file for which imported class names are being collected.
   * @param statements a list of import module statements that specify the modules from which classes are imported.
   * @param list       a list of import objects representing the imports from which class names need to be collected.
   * @return a map of class names and used module imports.
   */
  private static Map<String, PsiImportModuleStatement> collectNamesImportedByModules(PsiJavaFile file,
                                                                                     List<PsiImportModuleStatement> statements,
                                                                                     List<Pair<String, Boolean>> list) {
    List<PsiImportModuleStatement> moduleImports =
      new ArrayList<>(ContainerUtil.filterIsInstance(ImportsUtil.getAllImplicitImports(file), PsiImportModuleStatement.class));
    moduleImports.addAll(statements);

    Map<String, PsiImportModuleStatement> usedClasses = new HashMap<>();
    for (Pair<String, Boolean> anImport : list) {
      if (anImport.getSecond()) {
        continue;
      }
      String qualifiedName = anImport.getFirst();
      String referencePackageName = StringUtil.getPackageName(qualifiedName);
      String referenceShortName = StringUtil.getShortName(qualifiedName);
      if (referencePackageName.isEmpty() || referenceShortName.isEmpty()) {
        continue;
      }
      for (PsiImportModuleStatement statement : moduleImports) {
        PsiPackageAccessibilityStatement importedPackage = statement.findImportedPackage(referencePackageName);
        if (importedPackage == null) {
          continue;
        }
        PsiJavaCodeReferenceElement packageReference = importedPackage.getPackageReference();
        if (packageReference == null) {
          continue;
        }
        PsiElement resolved = packageReference.resolve();
        if (!(resolved instanceof PsiJavaPackage psiPackage)) {
          continue;
        }
        if (!psiPackage.containsClassNamed(referenceShortName)) {
          continue;
        }
        usedClasses.put(anImport.getFirst(), statement);
      }
    }
    return usedClasses;
  }

  /**
   * Collects the module import statements from the specified Java file, considering the code style settings, to insert in the new import list
   * If there are two modules, one of which (parent) includes another, only this parent will be taken
   *
   * @param file     the Java file from which module import statements are collected.
   * @param settings the code style settings that determine whether module imports should be preserved.
   * @return a list of module import statements present in the Java file.
   */
  private static List<PsiImportModuleStatement> collectModuleImports(PsiJavaFile file, CodeStyleValues settings) {
    if (!settings.get(JavaCodeStyle.PRESERVE_MODULE_IMPORTS)) {
      return Collections.emptyList();
    }
    PsiImportList importList = file.getImportList();
    if (importList == null) {
      return Collections.emptyList();
    }
    return ImportUtils.optimizeModuleImports(file);
  }

  /**
   * Removes on-demand imports from the given map if all corresponding elements are present in the singles set
   * (individually imported) or implicitly imported.
   */
  private static void deleteOnDemandIfAllIsSingle(Map<String, Boolean> onDemand,
                                                  List<Pair<String, Boolean>> allList,
                                                  Set<String> singles,
                                                  ImportUtils.ImplicitImportChecker checker) {
    Set<String> save = new HashSet<>();
    if (singles.isEmpty()) {
      return;
    }
    for (Pair<String, Boolean> anImport : allList) {
      String name = anImport.getFirst();
      boolean isStatic = anImport.getSecond();
      String packageOrClassName = StringUtil.getPackageName(name);
      boolean implicitlyImported = checker.isImplicitlyImported(name, isStatic);
      if (!singles.contains(name) && !implicitlyImported && onDemand.containsKey(packageOrClassName)) {
        save.add(packageOrClassName);
      }
    }
    onDemand.keySet().retainAll(save);
  }

  private static boolean isImplicitlyImported(@Nullable PsiClass psiClass, ImportUtils.ImplicitImportChecker checker) {
    if (psiClass == null) {
      return false;
    }
    String qualifiedName = psiClass.getQualifiedName();
    if (qualifiedName == null) {
      return false;
    }
    return checker.isImplicitlyImported(qualifiedName, psiClass.hasModifierProperty(PsiModifier.STATIC));
  }

  /**
   * Adds import if it is needed.
   *
   * @return false when the FQ-name have to be used in code (e.g. when conflicting imports already exist)
   */
  public boolean addImport(PsiJavaFile file, PsiClass refClass) {
    return addImport(file, refClass, false);
  }

  private boolean addImport(PsiJavaFile file, PsiClass refClass, boolean forceReimport) {
    JavaPsiFacade facade = JavaPsiFacade.getInstance(file.getProject());
    PsiElementFactory factory = facade.getElementFactory();
    PsiResolveHelper helper = facade.getResolveHelper();

    String className = refClass.getQualifiedName();
    if (className == null) {
      return true;
    }

    if (!ImportFilter.shouldImport(file, className)) {
      return false;
    }
    String packageName = getPackageOrClassName(className);
    String shortName = PsiNameHelper.getShortClassName(className);

    findUnusedSingleImport(file, shortName, className).ifPresent(PsiElement::delete);
    PsiClass conflictSingleRef = findSingleImportByShortName(file, shortName);
    if (conflictSingleRef != null && !forceReimport) {
      return className.equals(conflictSingleRef.getQualifiedName());
    }

    PsiClass curRefClass = helper.resolveReferencedClass(shortName, file);
    if (file.getManager().areElementsEquivalent(refClass, curRefClass)) {
      return true;
    }

    boolean useOnDemand = true;
    if (packageName.isEmpty()) {
      useOnDemand = false;
    }

    PsiElement conflictPackageRef = findImportOnDemand(file, packageName);
    if (conflictPackageRef != null) {
      useOnDemand = false;
    }

    List<PsiClass> classesToReimport = new ArrayList<>();

    List<PsiJavaCodeReferenceElement> importRefs = getImportsFromPackage(file, packageName);
    if (useOnDemand) {
      if (mySettings.get(JavaCodeStyle.USE_SINGLE_CLASS_IMPORTS) &&
          importRefs.size() + 1 < mySettings.get(JavaCodeStyle.CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND) &&
          !mySettings.get(JavaCodeStyle.PACKAGES_TO_USE_IMPORT_ON_DEMAND).contains(packageName)) {
        useOnDemand = false;
      }
      // name of class we try to import is the same as of the class defined in this package
      if (containsInCurrentPackage(file, curRefClass)) {
        useOnDemand = true;
      }
      // check conflicts
      if (useOnDemand) {
        PsiElement[] onDemandRefs = file.getOnDemandImports(true, true);
        List<String> refTexts = new ArrayList<>(onDemandRefs.length);
        for (PsiElement ref : onDemandRefs) {
          String refName = ref instanceof PsiClass ? ((PsiClass) ref).getQualifiedName() : ((PsiPackage) ref).getQualifiedName();
          refTexts.add(refName);
        }
        calcClassesToReimport(file, facade, helper, packageName, refTexts, classesToReimport);
      }
    }

    if (useOnDemand &&
        refClass.getContainingClass() != null &&
        JavaCodeStyle.isInnerClassImported(mySettings, PsiNameHelper.getShortClassName(className)) &&
        containsInCurrentPackage(file, curRefClass)) {
      return false;
    }

    if (curRefClass != null) {
      if (!classesToReimport.isEmpty()) {
        return false;
      } else {
        useOnDemand = false;
      }
    }

    try {
      PsiImportList importList = file.getImportList();
      assert importList != null : file;
      PsiImportStatement statement = useOnDemand ? factory.createImportStatementOnDemand(packageName) : factory.createImportStatement(refClass);
      importList.add(statement);
      if (useOnDemand) {
        for (PsiJavaCodeReferenceElement ref : importRefs) {
          LOG.assertTrue(ref.getParent() instanceof PsiImportStatement);
          if (!ref.isValid()) {
            continue; // todo[dsl] Q?
          }
          PsiImportStatement importStatement = (PsiImportStatement) ref.getParent();
          if (importStatement.isForeignFileImport()) {
            // we should not optimize imports from include files
            continue;
          }
          classesToReimport.add((PsiClass) ref.resolve());
          importStatement.delete();
        }
      }

      for (PsiClass aClass : classesToReimport) {
        if (aClass != null) {
          addImport(file, aClass, true);
        }
      }
    } catch (IncorrectOperationException e) {
      LOG.error(e);
    }
    return true;
  }

  private static Optional<PsiImportStatement> findUnusedSingleImport(PsiJavaFile file, String shortName, String fqName) {
    PsiImportList importList = file.getImportList();
    if (importList != null) {
      for (PsiImportStatement statement : importList.getImportStatements()) {
        PsiJavaCodeReferenceElement ref = statement.getImportReference();
        if (!statement.isOnDemand() && ref != null && shortName.equals(ref.getReferenceName()) &&
            !fqName.equals(statement.getQualifiedName())) {
          PsiElement target = statement.resolve();
          if (target instanceof PsiClass) {
            Collection<PsiReference> all = ReferencesSearch.search(target, new LocalSearchScope(file)).findAll();
            if (all.size() == 1 && PsiTreeUtil.isAncestor(statement, all.iterator().next().getElement(), true)) {
              return Optional.of(statement);
            }
          }
        }
      }
    }
    return Optional.empty();
  }

  private static boolean containsInCurrentPackage(PsiJavaFile file, PsiClass curRefClass) {
    if (curRefClass != null) {
      String curRefClassQualifiedName = curRefClass.getQualifiedName();
      if (curRefClassQualifiedName != null &&
          ArrayUtil.find(file.getImplicitlyImportedPackages(), StringUtil.getPackageName(curRefClassQualifiedName)) < 0) {
        return true;
      }
    }
    return false;
  }

  private static void calcClassesToReimport(PsiJavaFile file,
                                            JavaPsiFacade facade,
                                            PsiResolveHelper helper,
                                            String packageName,
                                            Collection<String> onDemandRefs,
                                            List<? super PsiClass> outClassesToReimport) {
    if (onDemandRefs.isEmpty()) {
      return;
    }
    PsiPackage aPackage = facade.findPackage(packageName);
    if (aPackage == null) {
      return;
    }
    PsiDirectory[] dirs = aPackage.getDirectories();
    GlobalSearchScope resolveScope = file.getResolveScope();
    for (PsiDirectory dir : dirs) {
      PsiFile[] files = dir.getFiles(); // do not iterate classes - too slow when not loaded
      for (PsiFile aFile : files) {
        if (!(aFile instanceof PsiJavaFile)) {
          continue;
        }
        String name = aFile.getVirtualFile().getNameWithoutExtension();
        for (String refName : onDemandRefs) {
          String conflictClassName = refName + "." + name;
          PsiClass conflictClass = facade.findClass(conflictClassName, resolveScope);
          if (conflictClass == null || !helper.isAccessible(conflictClass, file, null)) {
            continue;
          }
          String conflictClassName2 = packageName + "." + name;
          PsiClass conflictClass2 = facade.findClass(conflictClassName2, resolveScope);
          if (conflictClass2 != null &&
              helper.isAccessible(conflictClass2, file, null) &&
              ReferencesSearch.search(conflictClass, new LocalSearchScope(file), false).findFirst() != null) {
            outClassesToReimport.add(conflictClass);
          }
        }
      }
    }
  }

  private static List<PsiJavaCodeReferenceElement> getImportsFromPackage(PsiJavaFile file, String packageName) {
    PsiClass[] refs = file.getSingleClassImports(true);
    List<PsiJavaCodeReferenceElement> array = new ArrayList<>();
    for (PsiClass ref1 : refs) {
      String className = ref1.getQualifiedName();
      if (getPackageOrClassName(className).equals(packageName)) {
        PsiJavaCodeReferenceElement ref = file.findImportReferenceTo(ref1);
        if (ref != null) {
          array.add(ref);
        }
      }
    }
    return array;
  }

  private static PsiClass findSingleImportByShortName(final PsiJavaFile file, String shortClassName) {
    PsiClass[] refs = file.getSingleClassImports(true);
    for (PsiClass ref : refs) {
      String className = ref.getQualifiedName();
      if (className != null && PsiNameHelper.getShortClassName(className).equals(shortClassName)) {
        return ref;
      }
    }
    for (PsiClass aClass : file.getClasses()) {
      String className = aClass.getQualifiedName();
      if (className != null && PsiNameHelper.getShortClassName(className).equals(shortClassName)) {
        return aClass;
      }
    }

    // there maybe a class imported implicitly from current package
    String packageName = file.getPackageName();
    if (!StringUtil.isEmptyOrSpaces(packageName)) {
      String fqn = packageName + "." + shortClassName;
      final PsiClass aClass = JavaPsiFacade.getInstance(file.getProject()).findClass(fqn, file.getResolveScope());
      if (aClass != null) {
        final boolean[] foundRef = {false};
        // check if that short name referenced in the file
        file.accept(new JavaRecursiveElementWalkingVisitor() {
          @Override
          public void visitElement(PsiElement element) {
            if (foundRef[0]) {
              return;
            }
            super.visitElement(element);
          }

          @Override
          public void visitReferenceElement(PsiJavaCodeReferenceElement reference) {
            if (file.getManager().areElementsEquivalent(reference.resolve(), aClass)) {
              foundRef[0] = true;
            }
            super.visitReferenceElement(reference);
          }
        });
        if (foundRef[0]) {
          return aClass;
        }
      }
    }
    return null;
  }

  private static PsiPackage findImportOnDemand(PsiJavaFile file, String packageName) {
    PsiElement[] refs = file.getOnDemandImports(false, true);
    for (PsiElement ref : refs) {
      if (ref instanceof PsiPackage && ((PsiPackage) ref).getQualifiedName().equals(packageName)) {
        return (PsiPackage) ref;
      }
    }
    return null;
  }

  public static boolean isAlreadyImported(PsiJavaFile file, String fullyQualifiedName) {
    String className = extractClassName(file, fullyQualifiedName);

    Project project = file.getProject();
    PsiResolveHelper resolveHelper = PsiResolveHelper.getInstance(project);

    PsiClass psiClass = resolveHelper.resolveReferencedClass(className, file);
    return psiClass != null && fullyQualifiedName.equals(psiClass.getQualifiedName());
  }

  private static String extractClassName(PsiJavaFile file, String fullyQualifiedName) {
    for (PsiClass aClass : file.getClasses()) {
      String outerClassName = aClass.getQualifiedName();
      if (outerClassName != null && fullyQualifiedName.startsWith(outerClassName)) {
        return fullyQualifiedName.substring(outerClassName.lastIndexOf('.') + 1);
      }
    }

    return ClassUtil.extractClassName(fullyQualifiedName);
  }

  public ASTNode getDefaultAnchor(PsiImportList list, PsiImportStatementBase statement) {
    PsiJavaCodeReferenceElement ref = statement.getImportReference();
    if (ref == null) {
      return null;
    }

    int entryIndex = findEntryIndex(statement);
    PsiImportStatementBase[] allStatements = list.getAllImportStatements();
    int[] entries = ArrayUtil.newIntArray(allStatements.length);
    List<PsiImportStatementBase> statements = new ArrayList<>();
    for (int i = 0; i < allStatements.length; i++) {
      PsiImportStatementBase statement1 = allStatements[i];
      int entryIndex1 = findEntryIndex(statement1);
      entries[i] = entryIndex1;
      if (entryIndex1 == entryIndex) {
        statements.add(statement1);
      }
    }

    if (statements.isEmpty()) {
      int index;
      for (index = entries.length - 1; index >= 0; index--) {
        if (entries[index] < entryIndex) {
          break;
        }
      }
      index++;
      return index < entries.length ? SourceTreeToPsiMap.psiElementToTree(allStatements[index]) : null;
    } else {
      String refText = ref.getCanonicalText();
      if (statement.isOnDemand()) {
        refText += ".";
      }

      PsiImportStatementBase insertBefore = null;
      PsiImportStatementBase insertAfter = null;
      for (PsiImportStatementBase statement1 : statements) {
        PsiJavaCodeReferenceElement ref1 = statement1.getImportReference();
        if (ref1 == null) {
          continue;
        }
        String refTextThis = ref1.getCanonicalText();
        if (statement1.isOnDemand()) {
          refTextThis += ".";
        }

        int comp = Comparing.compare(refText, refTextThis);
        if (comp < 0 && insertBefore == null) {
          insertBefore = statement1;
        }
        if (comp > 0) {
          insertAfter = statement1;
        }
      }

      if (insertBefore != null) {
        return insertBefore.getNode();
      }
      if (insertAfter != null) {
        return insertAfter.getNode().getTreeNext();
      }
      return null;
    }
  }

  public int getEmptyLinesBetween(PsiImportStatementBase statement1, PsiImportStatementBase statement2) {
    int index1 = findEntryIndex(statement1);
    int index2 = findEntryIndex(statement2);
    if (index1 == index2) {
      return 0;
    }
    if (index1 > index2) {
      int t = index1;
      index1 = index2;
      index2 = t;
    }
    PackageEntry[] entries = mySettings.get(JavaCodeStyle.IMPORT_LAYOUT_TABLE).getEntries();
    int maxSpace = 0;
    for (int i = index1 + 1; i < index2; i++) {
      if (entries[i] == PackageEntry.BLANK_LINE_ENTRY) {
        int space = 0;
        do {
          space++;
        }
        while (entries[++i] == PackageEntry.BLANK_LINE_ENTRY);
        maxSpace = Math.max(maxSpace, space);
      }
    }
    return maxSpace;
  }

  private static boolean isToUseImportOnDemand(String packageName,
                                               int classCount,
                                               boolean isStaticImportNeeded,
                                               CodeStyleValues settings) {
    if (!settings.get(JavaCodeStyle.USE_SINGLE_CLASS_IMPORTS)) {
      return true;
    }
    int limitCount = isStaticImportNeeded ? settings.get(JavaCodeStyle.NAMES_COUNT_TO_USE_IMPORT_ON_DEMAND) :
        settings.get(JavaCodeStyle.CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND);
    if (classCount >= limitCount) {
      return true;
    }
    if (packageName.isEmpty()) {
      return false;
    }
    PackageEntryTable table = settings.get(JavaCodeStyle.PACKAGES_TO_USE_IMPORT_ON_DEMAND);
    return table.contains(packageName);
  }

  private static int findEntryIndex(String packageName, boolean isStatic, boolean isModule, PackageEntry[] entries) {
    PackageEntry bestEntry = null;
    int bestEntryIndex = -1;
    int allOtherStaticIndex = -1;
    int allOtherIndex = -1;
    for (int i = 0; i < entries.length; i++) {
      PackageEntry entry = entries[i];
      if (entry == PackageEntry.ALL_OTHER_STATIC_IMPORTS_ENTRY) {
        allOtherStaticIndex = i;
      }
      if (!isModule && entry == PackageEntry.ALL_OTHER_IMPORTS_ENTRY) {
        allOtherIndex = i;
      }
      if (!isModule && entry.isBetterMatchForPackageThan(bestEntry, packageName, isStatic)) {
        bestEntry = entry;
        bestEntryIndex = i;
      }
      if (isModule && entry == PackageEntry.ALL_MODULE_IMPORTS) {
        bestEntryIndex = i;
      }
    }
    if (bestEntryIndex == -1 && isStatic && allOtherStaticIndex == -1 && allOtherIndex != -1) {
      // if no layout for static imports specified, put them among all others
      bestEntryIndex = allOtherIndex;
    }
    return bestEntryIndex;
  }

  int findEntryIndex(PsiImportStatementBase statement) {
    PackageEntry[] entries = mySettings.get(JavaCodeStyle.IMPORT_LAYOUT_TABLE).getEntries();
    if (statement instanceof PsiImportModuleStatement) {
      return findEntryIndex("", false, true, entries);
    }
    PsiJavaCodeReferenceElement ref = statement.getImportReference();
    if (ref == null) {
      return -1;
    }
    String packageName;
    if (statement.isOnDemand()) {
      packageName = ref.getCanonicalText();
    } else {
      String className = ref.getCanonicalText();
      packageName = getPackageOrClassName(className);
    }
    boolean isStatic = mySettings.get(JavaCodeStyle.LAYOUT_STATIC_IMPORTS_SEPARATELY) && statement instanceof PsiImportStaticStatement;
    return findEntryIndex(packageName, isStatic, false, entries);
  }

  public static boolean hasConflictingOnDemandImport(PsiJavaFile file, PsiClass psiClass, String referenceName) {
    Collection<Pair<String, Boolean>> resultList = collectNamesToImport(file, new ArrayList<>());
    String qualifiedName = psiClass.getQualifiedName();
    for (Pair<String, Boolean> pair : resultList) {
      if (pair.second &&
          referenceName.equals(StringUtil.getShortName(pair.first)) &&
          !StringUtil.getPackageName(pair.first).equals(qualifiedName)) {
        return true;
      }
    }

    PsiImportList importList = file.getImportList();
    if (importList == null) {
      return false;
    }
    Set<String> onDemandImportedClasses = Arrays.stream(importList.getImportStaticStatements())
        .filter(statement -> statement.isOnDemand())
        .map(statement -> statement.resolveTargetClass())
        .filter(aClass -> aClass != null)
        .map(aClass -> aClass.getQualifiedName()).collect(toSet());
    String newImport = StringUtil.getQualifiedName(qualifiedName, referenceName);
    Set<String> singleImports = findSingleImports(file, Collections.singletonList(Pair.create(newImport, true)), onDemandImportedClasses,
                                                  Collections.emptySet(), ImportUtils.createImplicitImportChecker(file));

    return singleImports.contains(newImport);
  }

  // returns list of (name, isImportStatic) pairs
  private static Collection<Pair<String, Boolean>> collectNamesToImport(PsiJavaFile file, List<? super PsiElement> comments) {
    Set<Pair<String, Boolean>> names = new HashSet<>();

    //final JspFile jspFile = JspPsiUtil.getJspFile(file);
    collectNamesToImport(names, comments, file, null);
    /*if(jspFile != null)
		{
			PsiFile[] files = ArrayUtil.mergeArrays(JspSpiUtil.getIncludingFiles(jspFile), JspSpiUtil.getIncludedFiles(jspFile));
			for(PsiFile includingFile : files)
			{
				final PsiFile javaRoot = includingFile.getViewProvider().getPsi(JavaLanguage.INSTANCE);
				if(javaRoot instanceof PsiJavaFile && file != javaRoot)
				{
					collectNamesToImport(names, comments, (PsiJavaFile) javaRoot, jspFile);
				}
			}
		} */

    addUnresolvedImportNames(names, file);

    return names;
  }

  private static void collectNamesToImport(Set<? super Pair<String, Boolean>> names,
                                           List<? super PsiElement> comments,
                                           PsiJavaFile file,
                                           PsiFile context) {
    String packageName = file.getPackageName();

    List<PsiFile> roots = file.getViewProvider().getAllFiles();
    for (PsiElement root : roots) {
      addNamesToImport(names, comments, root, packageName, context);
    }
  }

  private static void addNamesToImport(Set<? super Pair<String, Boolean>> names,
                                       List<? super PsiElement> comments,
                                       PsiElement scope,
                                       String thisPackageName,
                                       PsiFile context) {
    if (scope instanceof PsiImportList) {
      return;
    }

    LinkedList<PsiElement> stack = new LinkedList<>();
    stack.add(scope);
    while (!stack.isEmpty()) {
      PsiElement child = stack.removeFirst();
      if (child instanceof PsiImportList) {
        for (PsiElement element : child.getChildren()) {
          if (element == null) {
            continue;
          }
          ASTNode node = element.getNode();
          if (node == null) {
            continue;
          }
          IElementType elementType = node.getElementType();
          if (!ElementType.IMPORT_STATEMENT_BASE_BIT_SET.contains(elementType) &&
              !JavaJspElementType.WHITE_SPACE_BIT_SET.contains(elementType)) {
            comments.add(element);
          }
        }
        continue;
      }
      if (child instanceof PsiLiteralExpression) {
        continue;
      }
      ContainerUtil.addAll(stack, child.getChildren());

      for (PsiReference reference : child.getReferences()) {
        JavaResolveResult resolveResult = HighlightVisitorImpl.resolveJavaReference(reference);
        if (resolveResult == null) {
          continue;
        }

        PsiJavaCodeReferenceElement referenceElement = null;
        if (reference instanceof PsiJavaReference) {
          PsiJavaReference javaReference = (PsiJavaReference) reference;
          if (javaReference instanceof JavaClassReference && ((JavaClassReference) javaReference).getContextReference() != null) {
            continue;
          }
          referenceElement = null;
          if (reference instanceof PsiJavaCodeReferenceElement) {
            referenceElement = (PsiJavaCodeReferenceElement) child;
            if (referenceElement.getQualifier() != null) {
              continue;
            }
            if (reference instanceof PsiJavaCodeReferenceElementImpl
                && ((PsiJavaCodeReferenceElementImpl) reference).getKindEnum(((PsiJavaCodeReferenceElementImpl) reference).getContainingFile()) == PsiJavaCodeReferenceElementImpl
                .Kind.CLASS_IN_QUALIFIED_NEW_KIND) {
              continue;
            }
          }
        }

        PsiElement refElement = resolveResult.getElement();

        PsiElement currentFileResolveScope = resolveResult.getCurrentFileResolveScope();
        if (!(currentFileResolveScope instanceof PsiImportStatementBase) && refElement != null) {
          continue;
        }
        if (context != null &&
            refElement != null &&
            (!currentFileResolveScope.isValid()/* ||
								currentFileResolveScope instanceof JspxImportStatement && context != ((JspxImportStatement) currentFileResolveScope).getDeclarationFile()*/)) {
          continue;
        }

        if (refElement == null && referenceElement != null) {
          refElement = ResolveClassUtil.resolveClass(referenceElement, referenceElement.getContainingFile()); // might be uncomplete code
        }
        if (refElement == null) {
          continue;
        }

        if (referenceElement != null) {
          if (currentFileResolveScope instanceof PsiImportStaticStatement) {
            PsiImportStaticStatement importStaticStatement = (PsiImportStaticStatement) currentFileResolveScope;
            String name = importStaticStatement.getImportReference().getCanonicalText();
            if (importStaticStatement.isOnDemand()) {
              String refName = referenceElement.getReferenceName();
              if (refName != null) {
                name = name + "." + refName;
              }
            }
            names.add(Pair.create(name, Boolean.TRUE));
            continue;
          }
        }

        if (refElement instanceof PsiClass) {
          String qName = ((PsiClass) refElement).getQualifiedName();
          if (qName == null || hasPackage(qName, thisPackageName)) {
            continue;
          }
          names.add(Pair.create(qName, Boolean.FALSE));
        }
      }
    }
  }

  private static void addUnresolvedImportNames(final Set<? super Pair<String, Boolean>> namesToImport, PsiJavaFile file) {
    PsiImportList importList = file.getImportList();
    PsiImportStatementBase[] imports = importList == null ? PsiImportStatementBase.EMPTY_ARRAY : importList.getAllImportStatements();
    final Map<String, Pair<String, Boolean>> unresolvedNames = new HashMap<>();
    Set<Pair<String, Boolean>> unresolvedOnDemand = new HashSet<>();
    for (PsiImportStatementBase anImport : imports) {
      PsiJavaCodeReferenceElement ref = anImport.getImportReference();
      if (ref == null) {
        continue;
      }
      JavaResolveResult[] results = ref.multiResolve(false);
      if (results.length == 0) {
        String text = ref.getCanonicalText();
        if (anImport.isOnDemand()) {
          text += ".*";
        }

        Pair<String, Boolean> pair = Pair.create(text, anImport instanceof PsiImportStaticStatement);
        if (anImport.isOnDemand()) {
          unresolvedOnDemand.add(pair);
        } else {
          unresolvedNames.put(ref.getReferenceName(), pair);
        }
      }
    }

    // do not optimize unresolved imports for things like JSP (IDEA-41814)
    if (file.getViewProvider().getLanguages().size() > 1 && file.getViewProvider().getBaseLanguage() != JavaLanguage.INSTANCE) {
      namesToImport.addAll(unresolvedOnDemand);
      namesToImport.addAll(unresolvedNames.values());
      return;
    }

    final boolean[] hasResolveProblem = {false};
    // do not visit imports
    for (PsiClass aClass : file.getClasses()) {
      if (!(aClass instanceof PsiCompiledElement)) {
        aClass.accept(new JavaRecursiveElementWalkingVisitor() {
          @Override
          public void visitReferenceElement(PsiJavaCodeReferenceElement reference) {
            String name = reference.getReferenceName();
            Pair<String, Boolean> pair = unresolvedNames.get(name);
            if (reference.multiResolve(false).length == 0) {
              hasResolveProblem[0] = true;
              if (pair != null) {
                namesToImport.add(pair);
                unresolvedNames.remove(name);
              }
            }
            super.visitReferenceElement(reference);
          }
        });
      }
    }
    if (hasResolveProblem[0]) {
      namesToImport.addAll(unresolvedOnDemand);
    }
    // otherwise, optimize out all red on demand imports for green file
  }

  static boolean isImplicitlyImported(String className, PsiJavaFile file) {
    String[] packageNames = file.getImplicitlyImportedPackages();
    for (String packageName : packageNames) {
      if (hasPackage(className, packageName)) {
        return true;
      }
    }
    return false;
  }

  static boolean hasPackage(String className, String packageName) {
    if (!className.startsWith(packageName)) {
      return false;
    }
    if (className.length() == packageName.length()) {
      return false;
    }
    if (!packageName.isEmpty() && className.charAt(packageName.length()) != '.') {
      return false;
    }
    return className.indexOf('.', packageName.length() + 1) < 0;
  }

  private static String getPackageOrClassName(String className) {
    int dotIndex = className.lastIndexOf('.');
    return dotIndex < 0 ? "" : className.substring(0, dotIndex);
  }
}
