package com.intellij.java.impl.codeInspection.inheritance.search;

import com.intellij.java.indexing.search.searches.DirectClassInheritorsSearch;
import com.intellij.java.language.psi.PsiClass;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.util.lang.Couple;
import consulo.virtualFileSystem.VirtualFile;

import java.util.*;
import java.util.function.Predicate;

/**
 * @author Dmitry Batkovich <dmitry.batkovich@jetbrains.com>
 */
public class InheritorsStatisticalDataSearch {

  /**
   * search for most used inheritors of superClass in scope
   *
   * @param aClass          - class that excluded from inheritors of superClass
   * @param minPercentRatio - head volume
   * @return - search results in relevant ordering (frequency descent)
   */
  @RequiredReadAction
  public static List<InheritorsStatisticsSearchResult> search(PsiClass superClass,
                                                              PsiClass aClass,
                                                              GlobalSearchScope scope,
                                                              int minPercentRatio) {
    String superClassName = superClass.getName();
    String aClassName = aClass.getName();
    Set<String> disabledNames = new HashSet<>();
    disabledNames.add(aClassName);
    disabledNames.add(superClassName);
    Set<InheritorsCountData> collector = new TreeSet<>();
    Couple<Integer> collectingResult = collectInheritorsInfo(superClass, collector, disabledNames);
    int allAnonymousInheritors = collectingResult.getSecond();
    int allInheritors = collectingResult.getFirst() + allAnonymousInheritors - 1;

    List<InheritorsStatisticsSearchResult> result = new ArrayList<>();

    Integer firstPercent = null;
    for (InheritorsCountData data : collector) {
      int inheritorsCount = data.getInheritorsCount();
      if (inheritorsCount < allAnonymousInheritors) {
        break;
      }
      int percent = (inheritorsCount * 100) / allInheritors;
      if (percent < 1) {
        break;
      }
      if (firstPercent == null) {
        firstPercent = percent;
      }
      else if (percent * minPercentRatio < firstPercent) {
        break;
      }

      PsiClass psiClass = data.getPsiClass();
      VirtualFile file = psiClass.getContainingFile().getVirtualFile();
      if (file != null && scope.contains(file)) {
        result.add(new InheritorsStatisticsSearchResult(psiClass, percent));
      }
    }
    return result;
  }

  @RequiredReadAction
  private static Couple<Integer> collectInheritorsInfo(PsiClass superClass, Set<InheritorsCountData> collector, Set<String> disabledNames) {
    return collectInheritorsInfo(superClass, collector, disabledNames, new HashSet<>(), new HashSet<>());
  }

  @RequiredReadAction
  private static Couple<Integer> collectInheritorsInfo(PsiClass aClass,
                                                              Set<InheritorsCountData> collector,
                                                              Set<String> disabledNames,
                                                              Set<String> processedElements,
                                                              Set<String> allNotAnonymousInheritors) {
    String className = aClass.getName();
    if (!processedElements.add(className)) return Couple.of(0, 0);

    MyInheritorsInfoProcessor processor = new MyInheritorsInfoProcessor(collector, disabledNames, processedElements);
    DirectClassInheritorsSearch.search(aClass).forEach(processor);

    allNotAnonymousInheritors.addAll(processor.getAllNotAnonymousInheritors());

    int allInheritorsCount = processor.getAllNotAnonymousInheritors().size() + processor.getAnonymousInheritorsCount();
    if (!aClass.isInterface() && allInheritorsCount != 0 && !disabledNames.contains(className)) {
      collector.add(new InheritorsCountData(aClass, allInheritorsCount));
    }
    return Couple.of(allNotAnonymousInheritors.size(), processor.getAnonymousInheritorsCount());
  }

  private static class MyInheritorsInfoProcessor implements Predicate<PsiClass> {
    private final Set<InheritorsCountData> myCollector;
    private final Set<String> myDisabledNames;
    private final Set<String> myProcessedElements;
    private final Set<String> myAllNotAnonymousInheritors;

    private MyInheritorsInfoProcessor(Set<InheritorsCountData> collector, Set<String> disabledNames, Set<String> processedElements) {
      myCollector = collector;
      myDisabledNames = disabledNames;
      myProcessedElements = processedElements;
      myAllNotAnonymousInheritors = new HashSet<>();
    }

    private int myAnonymousInheritorsCount = 0;

    private Set<String> getAllNotAnonymousInheritors() {
      return myAllNotAnonymousInheritors;
    }

    private int getAnonymousInheritorsCount() {
      return myAnonymousInheritorsCount;
    }

    @Override
    @RequiredReadAction
    public boolean test(PsiClass psiClass) {
      String inheritorName = psiClass.getName();
      if (inheritorName == null) {
        myAnonymousInheritorsCount++;
      }
      else {
        Couple<Integer> res =
          collectInheritorsInfo(psiClass, myCollector, myDisabledNames, myProcessedElements, myAllNotAnonymousInheritors);
        myAnonymousInheritorsCount += res.getSecond();
        if (!psiClass.isInterface()) {
          myAllNotAnonymousInheritors.add(inheritorName);
        }
      }
      return true;
    }
  }
}
