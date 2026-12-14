/*
 * Copyright 2000-2016 JetBrains s.r.o.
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

import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.ui.UIAccess;
import org.jspecify.annotations.Nullable;
import java.util.concurrent.CompletableFuture;
import com.intellij.java.analysis.impl.codeInsight.JavaPsiEquivalenceUtil;
import com.intellij.java.impl.codeInsight.completion.AllClassesGetter;
import com.intellij.java.impl.codeInsight.completion.JavaCompletionUtil;
import com.intellij.java.impl.refactoring.util.RefactoringUtil;
import com.intellij.java.indexing.search.searches.ClassInheritorsSearch;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiUtil;
import com.intellij.java.language.psi.util.TypeConversionUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.progress.ProgressManager;
import consulo.application.util.matcher.PrefixMatcher;
import consulo.application.util.query.FilteredQuery;
import consulo.application.util.query.Query;
import consulo.codeEditor.Editor;
import consulo.document.util.TextRange;
import consulo.fileEditor.FileEditorManager;
import consulo.java.analysis.codeInsight.JavaCodeInsightUtilCore;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.PsiEquivalenceUtil;
import consulo.language.editor.completion.CompletionUtilCore;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiReference;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.proximity.PsiProximityComparator;
import consulo.logging.Logger;
import consulo.navigation.OpenFileDescriptor;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.project.Project;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.JBTreeTraverser;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Predicate;

public class CodeInsightUtil extends JavaCodeInsightUtilCore {
    private static final Logger LOG = Logger.getInstance(CodeInsightUtil.class);

    @RequiredReadAction
    public static <T extends PsiMember & PsiDocCommentOwner> void sortIdenticalShortNamedMembers(T[] members, PsiReference context) {
        if (members.length <= 1) {
            return;
        }

        // the same proximity weighers are used in completion, where the leafness is critical
        PsiElement leaf = context.getElement().getFirstChild();
        Comparator<T> comparator = createSortIdenticalNamedMembersComparator(leaf);
        Arrays.sort(members, comparator);
    }

    @RequiredReadAction
    public static <T extends PsiMember & PsiDocCommentOwner> Comparator<T> createSortIdenticalNamedMembersComparator(PsiElement place) {
        PsiProximityComparator proximityComparator = new PsiProximityComparator(place);
        return (o1, o2) -> {
            boolean deprecated1 = JavaCompletionUtil.isEffectivelyDeprecated(o1);
            boolean deprecated2 = JavaCompletionUtil.isEffectivelyDeprecated(o2);
            if (deprecated1 && !deprecated2) {
                return 1;
            }
            if (!deprecated1 && deprecated2) {
                return -1;
            }
            int compare = proximityComparator.compare(o1, o2);
            if (compare != 0) {
                return compare;
            }

            String qName1 = o1 instanceof PsiClass ? ((PsiClass) o1).getQualifiedName() : null;
            String qName2 = o2 instanceof PsiClass ? ((PsiClass) o2).getQualifiedName() : null;
            if (qName1 == null || qName2 == null) {
                return 0;
            }
            return qName1.compareToIgnoreCase(qName2);
        };
    }

    @RequiredReadAction
    public static PsiExpression[] findExpressionOccurrences(PsiElement scope, PsiExpression expr) {
        List<PsiExpression> array = new ArrayList<>();
        addExpressionOccurrences(RefactoringUtil.unparenthesizeExpression(expr), array, scope);
        if (expr.isPhysical()) {
            boolean found = false;
            for (PsiExpression psiExpression : array) {
                if (PsiTreeUtil.isAncestor(expr, psiExpression, false) || PsiTreeUtil.isAncestor(psiExpression, expr, false)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                array.add(expr);
            }
        }
        return array.toArray(new PsiExpression[array.size()]);
    }

    @RequiredReadAction
    private static void addExpressionOccurrences(PsiExpression expr, List<PsiExpression> array, PsiElement scope) {
        PsiElement[] children = scope.getChildren();
        for (PsiElement child : children) {
            if (child instanceof PsiExpression expression
                && JavaPsiEquivalenceUtil.areExpressionsEquivalent(RefactoringUtil.unparenthesizeExpression(expression), expr)) {
                array.add(expression);
                continue;
            }
            addExpressionOccurrences(expr, array, child);
        }
    }

    @RequiredReadAction
    public static PsiExpression[] findReferenceExpressions(PsiElement scope, PsiElement referee) {
        List<PsiElement> array = new ArrayList<>();
        if (scope != null) {
            addReferenceExpressions(array, scope, referee);
        }
        return array.toArray(PsiExpression[]::new);
    }

    @RequiredReadAction
    private static void addReferenceExpressions(List<PsiElement> array, PsiElement scope, PsiElement referee) {
        PsiElement[] children = scope.getChildren();
        for (PsiElement child : children) {
            if (child instanceof PsiReferenceExpression refExpr) {
                PsiElement ref = refExpr.resolve();
                if (ref != null && PsiEquivalenceUtil.areElementsEquivalent(ref, referee)) {
                    array.add(child);
                }
            }
            addReferenceExpressions(array, child, referee);
        }
    }

    @RequiredReadAction
    public static CompletableFuture<@Nullable Editor> positionCursorAtLBraceAsync(Project project, PsiFile targetFile, PsiClass psiClass) {
        PsiElement lBrace = psiClass.getLBrace();
        return positionCursorAsync(project, targetFile, lBrace != null ? lBrace : psiClass);
    }

    @RequiredReadAction
    public static CompletableFuture<@Nullable Editor> positionCursorAsync(Project project, PsiFile targetFile, PsiElement element) {
        TextRange range = element.getTextRange();
        LOG.assertTrue(range != null, "element: " + element + "; valid: " + element.isValid());
        int textOffset = range.getStartOffset();

        OpenFileDescriptor descriptor =
            OpenFileDescriptorFactory.getInstance(project).builder(targetFile.getVirtualFile()).offset(textOffset).build();
        return FileEditorManager.getInstance(project).openTextEditorAsync(descriptor, true);
    }

    /**
     * Opens the editor at the element; when it is opened, runs the action with it in a command of its own, under write
     * action. The action is not run when the editor cannot be opened, or the element did not live till then.
     */
    @RequiredUIAccess
    public static void positionCursor(Project project, PsiFile targetFile, PsiElement element, Consumer<Editor> action) {
        runInEditor(project, element, positionCursorAsync(project, targetFile, element), action);
    }

    @RequiredUIAccess
    public static void runInEditor(Project project, PsiElement element, CompletableFuture<@Nullable Editor> opened, Consumer<Editor> action) {
        UIAccess uiAccess = UIAccess.current();
        opened.whenCompleteAsync((editor, error) -> {
            if (error != null || editor == null || editor.isDisposed() || project.isDisposed()) {
                return;
            }
            CommandProcessor.getInstance().newCommand()
                .project(project)
                .inWriteAction()
                .run(() -> {
                    if (element.isValid()) {
                        action.accept(editor);
                    }
                });
        }, uiAccess);
    }

    public static boolean preparePsiElementsForWrite(PsiElement... elements) {
        return FileModificationService.getInstance().preparePsiElementsForWrite(Arrays.asList(elements));
    }

    @RequiredReadAction
    public static void processSubTypes(
        PsiType psiType,
        PsiElement context,
        boolean getRawSubtypes,
        PrefixMatcher matcher,
        Consumer<PsiType> consumer
    ) {
        int arrayDim = psiType.getArrayDimensions();

        if (!(psiType.getDeepComponentType() instanceof PsiClassType classType)) {
            return;
        }

        PsiClassType baseType = JavaCompletionUtil.originalize(classType);
        PsiClassType.ClassResolveResult baseResult = baseType.resolveGenerics();
        PsiClass baseClass = baseResult.getElement();
        PsiSubstitutor baseSubstitutor = baseResult.getSubstitutor();
        if (baseClass == null) {
            return;
        }

        GlobalSearchScope scope = context.getResolveScope();

        Predicate<PsiClass> inheritorsProcessor = createInheritorsProcessor(
            context,
            baseType,
            arrayDim,
            getRawSubtypes,
            consumer,
            baseClass,
            baseSubstitutor
        );

        addContextTypeArguments(context, baseType, inheritorsProcessor);

        if (baseClass.isFinal()) {
            return;
        }

        if (matcher.getPrefix().length() > 2) {
            JBTreeTraverser<PsiClass> traverser = new JBTreeTraverser<>(c -> Arrays.asList(c.getInnerClasses()));
            AllClassesGetter.processJavaClasses(
                matcher,
                context.getProject(),
                scope,
                psiClass -> {
                    Iterable<PsiClass> inheritors = traverser.withRoot(psiClass).filter(c -> c.isInheritor(baseClass, true));
                    return ContainerUtil.process(inheritors, inheritorsProcessor);
                }
            );
        }
        else {
            Query<PsiClass> baseQuery = ClassInheritorsSearch.search(baseClass, scope, true, true, false);
            Query<PsiClass> query = new FilteredQuery<>(
                baseQuery,
                psiClass -> !(psiClass instanceof PsiTypeParameter)
                    && ContainerUtil.exists(JavaCompletionUtil.getAllLookupStrings(psiClass), matcher::prefixMatches)
            );
            query.forEach(inheritorsProcessor);
        }
    }

    @RequiredReadAction
    private static void addContextTypeArguments(PsiElement context, PsiClassType baseType, Predicate<PsiClass> inheritorsProcessor) {
        Set<String> usedNames = new HashSet<>();
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(context.getProject());
        PsiElement each = context;
        while (true) {
            PsiTypeParameterListOwner typed = PsiTreeUtil.getParentOfType(each, PsiTypeParameterListOwner.class);
            if (typed == null) {
                break;
            }
            for (PsiTypeParameter parameter : typed.getTypeParameters()) {
                if (baseType.isAssignableFrom(factory.createType(parameter)) && usedNames.add(parameter.getName())) {
                    inheritorsProcessor.test(CompletionUtilCore.getOriginalOrSelf(parameter));
                }
            }

            each = typed;
        }
    }

    @RequiredReadAction
    public static Predicate<PsiClass> createInheritorsProcessor(
        PsiElement context,
        PsiClassType baseType,
        int arrayDim,
        boolean getRawSubtypes,
        Consumer<PsiType> result,
        PsiClass baseClass,
        PsiSubstitutor baseSubstitutor
    ) {
        PsiManager manager = context.getManager();
        JavaPsiFacade facade = JavaPsiFacade.getInstance(manager.getProject());
        PsiResolveHelper resolveHelper = facade.getResolveHelper();

        return inheritor -> {
            ProgressManager.checkCanceled();

            if (!facade.getResolveHelper().isAccessible(inheritor, context, null)) {
                return true;
            }

            if (inheritor.getQualifiedName() == null
                && !manager.areElementsEquivalent(inheritor.getContainingFile(), context.getContainingFile().getOriginalFile())) {
                return true;
            }

            if (JavaCompletionUtil.isInExcludedPackage(inheritor, false)) {
                return true;
            }

            PsiSubstitutor superSubstitutor = TypeConversionUtil.getClassSubstitutor(baseClass, inheritor, PsiSubstitutor.EMPTY);
            if (superSubstitutor == null) {
                return true;
            }
            if (getRawSubtypes) {
                result.accept(createType(inheritor, facade.getElementFactory().createRawSubstitutor(inheritor), arrayDim));
                return true;
            }

            PsiSubstitutor inheritorSubstitutor = PsiSubstitutor.EMPTY;
            for (PsiTypeParameter inheritorParameter : PsiUtil.typeParametersIterable(inheritor)) {
                for (PsiTypeParameter baseParameter : PsiUtil.typeParametersIterable(baseClass)) {
                    PsiType substituted = superSubstitutor.substitute(baseParameter);
                    PsiType arg = baseSubstitutor.substitute(baseParameter);
                    if (arg instanceof PsiWildcardType) {
                        PsiType bound = ((PsiWildcardType) arg).getBound();
                        arg = bound != null ? bound : ((PsiWildcardType) arg).getExtendsBound();
                    }
                    PsiType substitution = resolveHelper.getSubstitutionForTypeParameter(
                        inheritorParameter,
                        substituted,
                        arg,
                        true,
                        PsiUtil.getLanguageLevel(context)
                    );
                    if (PsiType.NULL.equals(substitution)
                        || substitution != null && substitution.equalsToText(CommonClassNames.JAVA_LANG_OBJECT)
                        || substitution instanceof PsiWildcardType) {
                        continue;
                    }
                    if (substitution == null) {
                        result.accept(createType(inheritor, facade.getElementFactory().createRawSubstitutor(inheritor), arrayDim));
                        return true;
                    }
                    inheritorSubstitutor = inheritorSubstitutor.put(inheritorParameter, substitution);
                    break;
                }
            }

            PsiType toAdd = createType(inheritor, inheritorSubstitutor, arrayDim);
            if (baseType.isAssignableFrom(toAdd)) {
                result.accept(toAdd);
            }
            return true;
        };
    }

    private static PsiType createType(PsiClass cls, PsiSubstitutor currentSubstitutor, int arrayDim) {
        PsiElementFactory elementFactory = JavaPsiFacade.getInstance(cls.getProject()).getElementFactory();
        PsiType newType = elementFactory.createType(cls, currentSubstitutor);
        for (int i = 0; i < arrayDim; i++) {
            newType = newType.createArrayType();
        }
        return newType;
    }
}
