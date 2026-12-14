// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.

/*
 * @author max
 */
package com.intellij.java.impl.codeInsight.daemon.impl;

import consulo.navigation.NavigationRunner;
import com.intellij.java.impl.ide.util.MethodOrFunctionalExpressionPresentationProvider;
import com.intellij.java.impl.ide.util.PsiClassOrFunctionalExpressionPresentationProvider;
import com.intellij.java.indexing.search.searches.ClassInheritorsSearch;
import com.intellij.java.indexing.search.searches.FunctionalExpressionSearch;
import com.intellij.java.indexing.search.searches.OverridingMethodsSearch;
import com.intellij.java.language.impl.psi.impl.FindSuperElementsHelper;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.util.function.CommonProcessors;
import consulo.java.localize.JavaLocalize;
import consulo.language.editor.gutter.GutterIconNavigationHandler;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.editor.localize.DaemonLocalize;
import consulo.language.editor.ui.navigation.ItemWithPresentation;
import consulo.language.editor.ui.navigation.PsiTargetNavigationService;
import consulo.language.editor.ui.navigation.TargetPresentationProvider;
import consulo.language.editor.ui.navigation.TargetUpdaterTask;
import consulo.language.psi.NavigatablePsiElement;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiUtilCore;
import consulo.language.psi.resolve.PsiElementProcessor;
import consulo.language.psi.resolve.PsiElementProcessorAdapter;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.localize.LocalizeValue;
import consulo.project.DumbService;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ComponentEvent;
import consulo.ui.ex.action.IdeActions;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.concurrent.coroutine.CoroutineStep;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import jakarta.annotation.Nonnull;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

public class MarkerType {
    private final GutterIconNavigationHandler<PsiElement> handler;
    private final Function<PsiElement, String> myTooltip;
    private final String myDebugName;

    /**
     * @deprecated use {@link #MarkerType(String, Function, LineMarkerNavigator)} instead
     */
    @Deprecated
    public MarkerType(Function<PsiElement, String> tooltip, LineMarkerNavigator navigator) {
        this("Unknown", tooltip, navigator);
    }

    public MarkerType(
        String debugName,
        Function<PsiElement, String> tooltip,
        LineMarkerNavigator navigator
    ) {
        myTooltip = tooltip;
        myDebugName = debugName;
        handler = (e, elt) -> DumbService.getInstance(elt.getProject()).withAlternativeResolveEnabled(() -> navigator.browse(e, elt));
    }

    @Override
    public String toString() {
        return myDebugName;
    }

    public GutterIconNavigationHandler<PsiElement> getNavigationHandler() {
        return handler;
    }

    public Function<PsiElement, String> getTooltip() {
        return myTooltip;
    }

    public static final MarkerType OVERRIDING_METHOD = new MarkerType(
        "OVERRIDING_METHOD",
        element -> getParentMethod(element) instanceof PsiMethod method
            ? calculateOverridingMethodTooltip(method, method != element.getParent()) : null,
        new LineMarkerNavigator() {
            @Override
            public void browse(ComponentEvent<?> e, PsiElement element) {
                PsiElement parent = getParentMethod(element);
                if (!(parent instanceof PsiMethod method)) {
                    return;
                }
                navigateToOverridingMethod(e, method, method != element.getParent());
            }
        }
    );
    public static final MarkerType SIBLING_OVERRIDING_METHOD = new MarkerType(
        "SIBLING_OVERRIDING_METHOD",
        element -> getParentMethod(element) instanceof PsiMethod method ? calculateOverridingSiblingMethodTooltip(method) : null,
        new LineMarkerNavigator() {
            @Override
            public void browse(ComponentEvent<?> e, PsiElement element) {
                if (getParentMethod(element) instanceof PsiMethod method) {
                    navigateToSiblingOverridingMethod(e, method);
                }
            }
        }
    );

    @Nullable
    private static String calculateOverridingMethodTooltip(PsiMethod method, boolean acceptSelf) {
        PsiMethod[] superMethods = composeSuperMethods(method, acceptSelf);
        if (superMethods.length == 0) {
            return null;
        }

        String divider = GutterTooltipHelper.getElementDivider(false, false, superMethods.length);
        AtomicReference<String> reference = new AtomicReference<>(""); // optimization: calculate next divider only once
        return GutterTooltipHelper.getTooltipText(
            Arrays.asList(superMethods),
            superMethod -> getTooltipPrefix(method, superMethod, reference.getAndSet(divider)),
            superMethod -> isSameSignature(method, superMethod),
            IdeActions.ACTION_GOTO_SUPER
        );
    }

    @Nullable
    private static String calculateOverridingSiblingMethodTooltip(PsiMethod method) {
        FindSuperElementsHelper.SiblingInfo pair = FindSuperElementsHelper.getSiblingInfoInheritedViaSubClass(method);
        if (pair == null) {
            return null;
        }

        return GutterTooltipHelper.getTooltipText(
            Arrays.asList(pair.superMethod, pair.subClass),
            element -> element instanceof PsiMethod psiMethod ? getTooltipPrefix(method, psiMethod, "") : " via subclass ",
            element -> element instanceof PsiMethod psiMethod && isSameSignature(method, psiMethod),
            IdeActions.ACTION_GOTO_SUPER
        );
    }

    private static String getTooltipPrefix(PsiMethod method, PsiMethod superMethod, String prefix) {
        StringBuilder sb = new StringBuilder(prefix);
        boolean isAbstract = method.isAbstract();
        boolean isSuperAbstract = superMethod.isAbstract();
        sb.append(isSuperAbstract && !isAbstract ? "Implements method " : "Overrides method ");
        if (isSameSignature(method, superMethod)) {
            sb.append("in ");
        }
        return sb.toString();
    }

    private static boolean isSameSignature(PsiMethod method, PsiMethod superMethod) {
        return method.getSignature(PsiSubstitutor.EMPTY).equals(superMethod.getSignature(PsiSubstitutor.EMPTY));
    }

    private static <E extends PsiElement> PsiElementProcessor.CollectElementsWithLimit<E> getProcessor(int limit, boolean set) {
        return set
            ? new PsiElementProcessor.CollectElementsWithLimit<>(limit, new HashSet<>())
            : new PsiElementProcessor.CollectElementsWithLimit<>(limit);
    }

    private static String getFunctionalImplementationTooltip(PsiClass psiClass) {
        PsiElementProcessor.CollectElementsWithLimit<PsiFunctionalExpression> processor = getProcessor(5, true);
        FunctionalExpressionSearch.search(psiClass).forEach(new PsiElementProcessorAdapter<>(processor));
        if (processor.isOverflow()) {
            return getImplementationTooltip("Has several functional implementations");
        }
        if (processor.getCollection().isEmpty()) {
            return null;
        }
        return getImplementationTooltip(processor.getCollection(), "Is functionally implemented in");
    }

    private static String getImplementationTooltip(String prefix, PsiElement... elements) {
        return getImplementationTooltip(Arrays.asList(elements), prefix);
    }

    private static String getImplementationTooltip(Collection<? extends PsiElement> elements, String prefix) {
        return GutterTooltipHelper.getTooltipText(elements, prefix, true, IdeActions.ACTION_GOTO_IMPLEMENTATION);
    }

    @RequiredUIAccess
    private static void navigateToOverridingMethod(ComponentEvent<?> e, PsiMethod method, boolean acceptSelf) {
        PsiMethod[] superMethods = composeSuperMethods(method, acceptSelf);
        if (superMethods.length == 0) {
            return;
        }
        boolean showMethodNames = !PsiUtil.allMethodsHaveSameSignature(superMethods);
        openSuperMethods(e, method, Arrays.asList(superMethods), showMethodNames);
    }

    @RequiredUIAccess
    private static void navigateToSiblingOverridingMethod(ComponentEvent<?> e, PsiMethod method) {
        PsiMethod superMethod = FindSuperElementsHelper.getSiblingInheritedViaSubClass(method);
        if (superMethod == null) {
            return;
        }
        openSuperMethods(e, method, List.of(superMethod), false);
    }

    @RequiredUIAccess
    private static void openSuperMethods(ComponentEvent<?> e, PsiMethod method, List<PsiMethod> superMethods, boolean showMethodNames) {
        Application.get().getInstance(PsiTargetNavigationService.class)
            .<PsiMethod>newNavigator(() -> superMethods)
            .presentationProvider(new MethodOrFunctionalExpressionPresentationProvider(() -> showMethodNames))
            .title(DaemonLocalize.navigationTitleSuperMethod(method.getName()))
            .findUsagesTitle(DaemonLocalize.navigationFindusagesTitleSuperMethod(method.getName()))
            .navigate(e, method.getProject());
    }

    private static PsiMethod[] composeSuperMethods(PsiMethod method, boolean acceptSelf) {
        PsiElement[] superElements = FindSuperElementsHelper.findSuperElements(method);

        PsiMethod[] superMethods = ContainerUtil.map(superElements, element -> (PsiMethod)element, PsiMethod.EMPTY_ARRAY);
        if (acceptSelf) {
            superMethods = ArrayUtil.prepend(method, superMethods);
        }
        return superMethods;
    }

    private static PsiElement getParentMethod(PsiElement element) {
        PsiElement parent = element.getParent();
        PsiMethod interfaceMethod = LambdaUtil.getFunctionalInterfaceMethod(parent);
        return interfaceMethod != null ? interfaceMethod : parent;
    }

    public static final String SEARCHING_FOR_OVERRIDING_METHODS = "Searching for Overriding Methods";
    public static final MarkerType OVERRIDDEN_METHOD = new MarkerType(
        "OVERRIDDEN_METHOD",
        element -> element.getParent() instanceof PsiMethod method ? getOverriddenMethodTooltip(method) : null,
        new LineMarkerNavigator() {
            @Override
            public void browse(ComponentEvent<?> e, PsiElement element) {
                if (element.getParent() instanceof PsiMethod method) {
                    navigateToOverriddenMethod(e, method);
                }
            }
        }
    );

    private static String getOverriddenMethodTooltip(PsiMethod method) {
        PsiClass aClass = method.getContainingClass();
        if (aClass != null && CommonClassNames.JAVA_LANG_OBJECT.equals(aClass.getQualifiedName())) {
            return getImplementationTooltip("Is implemented in several subclasses");
        }

        PsiElementProcessor.CollectElementsWithLimit<PsiMethod> processor = getProcessor(5, false);
        GlobalSearchScope scope = GlobalSearchScope.allScope(PsiUtilCore.getProjectInReadAction(method));
        OverridingMethodsSearch.search(method, scope, true).forEach(new PsiElementProcessorAdapter<>(processor));

        boolean isAbstract = method.isAbstract();

        if (processor.isOverflow()) {
            return getImplementationTooltip(isAbstract ? "Is implemented in several subclasses" : "Is overridden in several subclasses");
        }

        PsiMethod[] overridings = processor.toArray(PsiMethod.EMPTY_ARRAY);
        if (overridings.length == 0) {
            return !isAbstract || aClass == null ? null : getFunctionalImplementationTooltip(aClass);
        }

        Arrays.sort(overridings, new MethodOrFunctionalExpressionPresentationProvider(() -> false).comparator());

        return getImplementationTooltip(isAbstract ? "Is implemented in" : "Is overridden in", overridings);
    }

    @RequiredUIAccess
    private static void navigateToOverriddenMethod(ComponentEvent<?> e, PsiMethod method) {
        if (DumbService.isDumb(method.getProject())) {
            DumbService.getInstance(method.getProject())
                .showDumbModeNotification(JavaLocalize.notificationNavigationToOverridingClasses());
            return;
        }

        // known only once the prefetch below is done, so the provider is handed a supplier rather than a value
        AtomicBoolean showMethodNames = new AtomicBoolean();
        MethodOrFunctionalExpressionPresentationProvider provider =
            new MethodOrFunctionalExpressionPresentationProvider(showMethodNames::get);

        CoroutineStep<Void, Collection<NavigatablePsiElement>> prefetch = CodeExecution.supply(() -> {
            PsiElementProcessor.CollectElementsWithLimit<PsiMethod> collectProcessor = getProcessor(2, true);
            PsiElementProcessor.CollectElementsWithLimit<PsiFunctionalExpression> collectExprProcessor = getProcessor(2, true);

            GlobalSearchScope scope = GlobalSearchScope.allScope(PsiUtilCore.getProjectInReadAction(method));
            OverridingMethodsSearch.search(method, scope, true).forEach(new PsiElementProcessorAdapter<>(collectProcessor));
            if (ReadAction.compute(method::isAbstract) && collectProcessor.getCollection().size() < 2) {
                PsiClass aClass = ReadAction.compute(method::getContainingClass);
                if (aClass != null) {
                    FunctionalExpressionSearch.search(aClass).forEach(new PsiElementProcessorAdapter<>(collectExprProcessor));
                }
            }

            PsiMethod[] methodOverriders = collectProcessor.toArray(PsiMethod.EMPTY_ARRAY);
            showMethodNames.set(ReadAction.compute(() -> !PsiUtil.allMethodsHaveSameSignature(methodOverriders)));

            List<NavigatablePsiElement> overridings = new ArrayList<>();
            overridings.addAll(collectProcessor.getCollection());
            overridings.addAll(collectExprProcessor.getCollection());
            ReadAction.run(() -> overridings.sort(provider.comparator()));
            return overridings;
        });

        Application.get().getInstance(PsiTargetNavigationService.class)
            .newNavigator(prefetch)
            .presentationProvider(provider)
            .findUsagesTitle(LocalizeValue.localizeTODO("Overriding methods of " + method.getName()))
            .updater(new OverridingMethodsUpdater(method, provider))
            .navigate(e, method.getProject());
    }

    private static final String SEARCHING_FOR_OVERRIDDEN_METHODS = "Searching for Overridden Methods";
    public static final MarkerType SUBCLASSED_CLASS = new MarkerType(
        "SUBCLASSED_CLASS",
        element -> element.getParent() instanceof PsiClass aClass ? getSubclassedClassTooltip(aClass) : null,
        new LineMarkerNavigator() {
            @Override
            public void browse(ComponentEvent<?> e, PsiElement element) {
                if (element.getParent() instanceof PsiClass aClass) {
                    navigateToSubclassedClass(e, aClass);
                }
            }
        }
    );

    // Used in Kotlin, please don't make private
    public static String getSubclassedClassTooltip(PsiClass aClass) {
        PsiElementProcessor.CollectElementsWithLimit<PsiClass> processor = getProcessor(5, true);
        ClassInheritorsSearch.search(aClass).forEach(new PsiElementProcessorAdapter<>(processor));

        if (processor.isOverflow()) {
            return getImplementationTooltip(aClass.isInterface() ? "Is implemented by several subclasses" : "Is overridden by several subclasses");
        }

        PsiClass[] subclasses = processor.toArray(PsiClass.EMPTY_ARRAY);
        if (subclasses.length == 0) {
            return getFunctionalImplementationTooltip(aClass);
        }

        Arrays.sort(subclasses, new PsiClassOrFunctionalExpressionPresentationProvider().comparator());

        return getImplementationTooltip(aClass.isInterface() ? "Is implemented by" : "Is subclassed by", subclasses);
    }

    // Used in Kotlin, please don't make private
    @RequiredUIAccess
    public static void navigateToSubclassedClass(ComponentEvent<?> e, PsiClass aClass) {
        navigateToSubclassedClass(e, aClass, new PsiClassOrFunctionalExpressionPresentationProvider());
    }

    // Used in Kotlin, please don't make private
    @RequiredUIAccess
    public static void navigateToSubclassedClass(
        ComponentEvent<?> e,
        PsiClass aClass,
        TargetPresentationProvider<? super NavigatablePsiElement> provider
    ) {
        if (DumbService.isDumb(aClass.getProject())) {
            DumbService.getInstance(aClass.getProject())
                .showDumbModeNotification("Navigation to overriding methods is not possible during index update");
            return;
        }

        CoroutineStep<Void, Collection<NavigatablePsiElement>> prefetch = CodeExecution.supply(() -> {
            PsiElementProcessor.FindElement<PsiClass> collectProcessor = new PsiElementProcessor.FindElement<>();
            PsiElementProcessor.FindElement<PsiFunctionalExpression> collectExprProcessor = new PsiElementProcessor.FindElement<>();

            ClassInheritorsSearch.search(aClass).forEach(new PsiElementProcessorAdapter<>(collectProcessor));
            if (collectProcessor.getFoundElement() == null) {
                FunctionalExpressionSearch.search(aClass).forEach(new PsiElementProcessorAdapter<>(collectExprProcessor));
            }

            List<NavigatablePsiElement> inheritors = new ArrayList<>();
            ContainerUtil.addIfNotNull(inheritors, collectProcessor.getFoundElement());
            ContainerUtil.addIfNotNull(inheritors, collectExprProcessor.getFoundElement());
            ReadAction.run(() -> inheritors.sort(provider.comparator()));
            return inheritors;
        });

        Application.get().getInstance(PsiTargetNavigationService.class)
            .newNavigator(prefetch)
            .presentationProvider(provider)
            .findUsagesTitle(CodeInsightLocalize.gotoImplementationFindusagesTitle(aClass.getName()))
            .updater(new SubclassUpdater(aClass, provider))
            .navigate(e, aClass.getProject());
    }

    private abstract static class SingleTargetUpdater extends TargetUpdaterTask<NavigatablePsiElement> {
        private SingleTargetUpdater(
            PsiElement anchor,
            String title,
            TargetPresentationProvider<? super NavigatablePsiElement> provider
        ) {
            super(anchor.getProject(), LocalizeValue.localizeTODO(title), provider);
        }

        /**
         * A search that ends up with a single hit had no choice to offer, so the popup steps aside and the
         * target is opened directly.
         */
        @Override
        @RequiredUIAccess
        public void onSuccess() {
            super.onSuccess();
            ItemWithPresentation<NavigatablePsiElement> only = getTheOnlyOneElement();
            NavigatablePsiElement element = only == null ? null : only.dereference();
            if (element != null) {
                NavigationRunner.navigate(element.getProject(), element, true);
                myPopup.cancel();
            }
        }
    }

    private static class SubclassUpdater extends SingleTargetUpdater {
        private final PsiClass myClass;

        private SubclassUpdater(PsiClass aClass, TargetPresentationProvider<? super NavigatablePsiElement> provider) {
            super(aClass, SEARCHING_FOR_OVERRIDDEN_METHODS, provider);
            myClass = aClass;
        }

        @Nonnull
        @Override
        public LocalizeValue getCaption(int size) {
            String suffix = isFinished() ? "" : " so far";
            return myClass.isInterface()
                ? CodeInsightLocalize.gotoImplementationChoosertitle(myClass.getName(), size, suffix)
                : DaemonLocalize.navigationTitleSubclass(myClass.getName(), size, suffix);
        }

        @Override
        public void run(ProgressIndicator indicator) {
            super.run(indicator);
            ClassInheritorsSearch.search(myClass, ReadAction.compute(myClass::getUseScope), true)
                .forEach(new CommonProcessors.CollectProcessor<>() {
                    @Override
                    public boolean test(PsiClass o) {
                        if (!updateElement(o)) {
                            indicator.cancel();
                        }
                        ProgressManager.checkCanceled();
                        return super.test(o);
                    }
                });

            FunctionalExpressionSearch.search(myClass).forEach(new CommonProcessors.CollectProcessor<>() {
                @Override
                public boolean test(PsiFunctionalExpression expr) {
                    if (!updateElement(expr)) {
                        indicator.cancel();
                    }
                    ProgressManager.checkCanceled();
                    return super.test(expr);
                }
            });
        }
    }

    private static class OverridingMethodsUpdater extends SingleTargetUpdater {
        private final PsiMethod myMethod;

        private OverridingMethodsUpdater(PsiMethod method, TargetPresentationProvider<? super NavigatablePsiElement> provider) {
            super(method, SEARCHING_FOR_OVERRIDING_METHODS, provider);
            myMethod = method;
        }

        @Nonnull
        @Override
        public LocalizeValue getCaption(int size) {
            return myMethod.isAbstract()
                ? DaemonLocalize.navigationTitleImplementationMethod(myMethod.getName(), size)
                : DaemonLocalize.navigationTitleOverriderMethod(myMethod.getName(), size);
        }

        @Override
        public void run(ProgressIndicator indicator) {
            super.run(indicator);
            GlobalSearchScope scope = GlobalSearchScope.allScope(PsiUtilCore.getProjectInReadAction(myMethod));
            OverridingMethodsSearch.search(myMethod, scope, true).forEach(
                new CommonProcessors.CollectProcessor<>() {
                    @Override
                    public boolean test(PsiMethod psiMethod) {
                        if (!updateElement(psiMethod)) {
                            indicator.cancel();
                        }
                        ProgressManager.checkCanceled();
                        return super.test(psiMethod);
                    }
                });
            if (ReadAction.compute(myMethod::isAbstract)) {
                PsiClass psiClass = ReadAction.compute(myMethod::getContainingClass);
                FunctionalExpressionSearch.search(psiClass).forEach(new CommonProcessors.CollectProcessor<>() {
                    @Override
                    public boolean test(PsiFunctionalExpression expr) {
                        if (!updateElement(expr)) {
                            indicator.cancel();
                        }
                        ProgressManager.checkCanceled();
                        return super.test(expr);
                    }
                });
            }
        }
    }
}
