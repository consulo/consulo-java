/*
 * Copyright 2000-2013 JetBrains s.r.o.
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

package consulo.java.impl.intelliLang;

import com.intellij.java.language.codeInsight.AnnotationUtil;
import com.intellij.java.language.patterns.PsiJavaPatterns;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.Result;
import consulo.annotation.access.RequiredReadAction;
import consulo.configurable.Configurable;
import consulo.java.impl.intelliLang.config.MethodParameterInjection;
import consulo.java.impl.intelliLang.localize.JavaInjectionLocalize;
import consulo.java.impl.intelliLang.config.ui.MethodParameterInjectionForm;
import consulo.java.impl.intelliLang.ui.AdvancedInjectionsConfigurable;
import consulo.java.impl.intelliLang.util.ContextComputationProcessor;
import consulo.java.impl.intelliLang.util.PsiUtilEx;
import consulo.language.Language;
import consulo.language.editor.WriteCommandAction;
import consulo.language.inject.advanced.*;
import consulo.language.inject.advanced.pattern.PatternCompiler;
import consulo.language.inject.advanced.ui.InjectionForm;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiLanguageInjectionHost;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;
import org.jdom.Element;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static consulo.java.impl.intelliLang.config.MethodParameterInjection.*;

/**
 * @author Gregory.Shrago
 */
@ExtensionImpl
public class JavaLanguageInjectionSupport extends AbstractLanguageInjectionSupport {
    public static final String JAVA_SUPPORT_ID = "java";

    private static boolean isMine( PsiLanguageInjectionHost psiElement) {
        return PsiUtilEx.isStringOrCharacterLiteral(psiElement);
    }

    public String getId() {
        return JAVA_SUPPORT_ID;
    }

    public Class[] getPatternClasses() {
        return new Class[]{PsiJavaPatterns.class};
    }

    public Configurable[] createSettings( Project project, Configuration configuration) {
        return new Configurable[]{new AdvancedInjectionsConfigurable(project, configuration)};
    }

    @Override
    public boolean isApplicableTo(PsiLanguageInjectionHost host) {
        return host instanceof PsiLiteralExpression;
    }

    public boolean addInjectionInPlace( Language language, PsiLanguageInjectionHost psiElement) {
        if (!isMine(psiElement)) {
            return false;
        }
        return doInjectInJava(psiElement.getProject(), psiElement, psiElement, language.getID());
    }

    public boolean removeInjectionInPlace( PsiLanguageInjectionHost psiElement) {
        if (!isMine(psiElement)) {
            return false;
        }
        HashMap<BaseInjection, Pair<PsiMethod, Integer>> injectionsMap = new HashMap<BaseInjection, Pair<PsiMethod, Integer>>();
        ArrayList<PsiElement> annotations = new ArrayList<PsiElement>();
        PsiLiteralExpression host = (PsiLiteralExpression) psiElement;
        Project project = host.getProject();
        Configuration configuration = Configuration.getProjectInstance(project);
        collectInjections(host, configuration, this, injectionsMap, annotations);

        if (injectionsMap.isEmpty() && annotations.isEmpty()) {
            return false;
        }
        ArrayList<BaseInjection> originalInjections = new ArrayList<BaseInjection>(injectionsMap.keySet());
        List<BaseInjection> newInjections = ContainerUtil.mapNotNull(originalInjections, injection -> {
            Pair<PsiMethod, Integer> pair = injectionsMap.get(injection);
            String placeText = getPatternStringForJavaPlace(pair.first, pair.second);
            BaseInjection newInjection = injection.copy();
            newInjection.setPlaceEnabled(placeText, false);
            return InjectorUtils.canBeRemoved(newInjection) ? null : newInjection;
        });
        configuration.replaceInjectionsWithUndo(project, newInjections, originalInjections, annotations);
        return true;
    }

    public boolean editInjectionInPlace( PsiLanguageInjectionHost psiElement) {
        if (!isMine(psiElement)) {
            return false;
        }
        HashMap<BaseInjection, Pair<PsiMethod, Integer>> injectionsMap = new HashMap<BaseInjection, Pair<PsiMethod, Integer>>();
        ArrayList<PsiElement> annotations = new ArrayList<PsiElement>();
        PsiLiteralExpression host = (PsiLiteralExpression) psiElement;
        Project project = host.getProject();
        Configuration configuration = Configuration.getProjectInstance(project);
        collectInjections(host, configuration, this, injectionsMap, annotations);
        if (injectionsMap.isEmpty() || !annotations.isEmpty()) {
            return false;
        }

        BaseInjection originalInjection = injectionsMap.keySet().iterator().next();
        MethodParameterInjection methodParameterInjection = createFrom(psiElement.getProject(), originalInjection,
            injectionsMap.get(originalInjection).first, false);
        if (methodParameterInjection == null) {
            return false;
        }

        MethodParameterInjection copy = methodParameterInjection.copy();
        InjectionEditorService.getInstance().showDialog(null, project, methodParameterInjection).whenComplete((edited, error) -> {
            if (error != null) {
                return;
            }

            BaseInjection newInjection = new BaseInjection(edited.getSupportId()).copyFrom(edited);
            newInjection.mergeOriginalPlacesFrom(copy, false);
            newInjection.mergeOriginalPlacesFrom(originalInjection, true);
            configuration.replaceInjectionsWithUndo(project, List.of(newInjection), List.of(originalInjection), List.of());
        });
        return true;
    }

    public BaseInjection createInjection( Element element) {
        if (element.getName().equals(MethodParameterInjection.class.getSimpleName())) {
            return new MethodParameterInjection();
        }
        else {
            return new BaseInjection(JAVA_SUPPORT_ID);
        }
    }

    private static boolean doInjectInJava( Project project,
                                          PsiElement psiElement,
                                          PsiLanguageInjectionHost host,
                                          String languageId) {
        PsiElement target = ContextComputationProcessor.getTopLevelInjectionTarget(psiElement);
        PsiElement parent = target.getParent();
        if (parent instanceof PsiReturnStatement ||
            parent instanceof PsiMethod ||
            parent instanceof PsiNameValuePair) {
            return doInjectInJavaMethod(project, findPsiMethod(parent), -1, host, languageId);
        }
        else if (parent instanceof PsiExpressionList && parent.getParent() instanceof PsiCallExpression) {
            return doInjectInJavaMethod(project, findPsiMethod(parent), findParameterIndex(target, (PsiExpressionList) parent), host, languageId);
        }
        else if (parent instanceof PsiAssignmentExpression) {
            PsiExpression psiExpression = ((PsiAssignmentExpression) parent).getLExpression();
            if (psiExpression instanceof PsiReferenceExpression) {
                PsiElement element = ((PsiReferenceExpression) psiExpression).resolve();
                if (element != null) {
                    return doInjectInJava(project, element, host, languageId);
                }
            }
        }
        else if (parent instanceof PsiVariable) {
            if (doAddLanguageAnnotation(project, (PsiModifierListOwner) parent, host, languageId)) {
                return true;
            }
        }
        else if (target instanceof PsiVariable) {
            if (doAddLanguageAnnotation(project, (PsiModifierListOwner) target, host, languageId)) {
                return true;
            }
        }
        return false;
    }

    public static boolean doAddLanguageAnnotation( Project project,
                                                  final PsiModifierListOwner modifierListOwner,
                                                  PsiLanguageInjectionHost host,
                                                  final String languageId) {
        if (modifierListOwner.getModifierList() == null || !PsiUtil.isLanguageLevel5OrHigher(modifierListOwner)) {
            return false;
        }
        Configuration.AdvancedConfiguration configuration = Configuration.getProjectInstance(project).getAdvancedConfiguration();
        if (!configuration.isSourceModificationAllowed()) {
            // todo add languageId comment
            host.putUserData(LanguageInjectionSupport.FIX_KEY, host1 -> {
                boolean allowed = configuration.isSourceModificationAllowed();
                configuration.setSourceModificationAllowed(true);
                try {
                    return doInjectInJava(project, host1, host1, languageId);
                }
                finally {
                    configuration.setSourceModificationAllowed(allowed);
                }
            });

            return false;
        }

        new WriteCommandAction(modifierListOwner.getProject(), modifierListOwner.getContainingFile()) {
            protected void run( Result result) throws Throwable {
                JVMElementFactory factory = JVMElementFactories.getFactory(modifierListOwner.getLanguage(), modifierListOwner.getProject());
                if (factory == null) {
                    factory = JavaPsiFacade.getElementFactory(modifierListOwner.getProject());
                }
                PsiAnnotation annotation = factory.createAnnotationFromText("@" + AnnotationUtil.LANGUAGE + "(\"" + languageId + "\")", modifierListOwner);
                PsiModifierList list = modifierListOwner.getModifierList();
                assert list != null;
                PsiAnnotation existingAnnotation = list.findAnnotation(AnnotationUtil.LANGUAGE);
                if (existingAnnotation != null) {
                    existingAnnotation.replace(annotation);
                }
                else {
                    list.addAfter(annotation, null);
                }
                JavaCodeStyleManager.getInstance(getProject()).shortenClassReferences(list);
            }
        }.execute();
        return true;
    }

    public static boolean doInjectInJavaMethod( Project project,
                                               @Nullable PsiMethod psiMethod,
                                               int parameterIndex,
                                               PsiLanguageInjectionHost host, String languageId) {
        if (psiMethod == null) {
            return false;
        }
        if (parameterIndex < -1) {
            return false;
        }
        if (parameterIndex >= psiMethod.getParameterList().getParametersCount()) {
            return false;
        }
        PsiModifierList methodModifiers = psiMethod.getModifierList();
        if (methodModifiers.hasModifierProperty(PsiModifier.PRIVATE) || methodModifiers.hasModifierProperty(PsiModifier.PACKAGE_LOCAL)) {
            return doAddLanguageAnnotation(project, parameterIndex >= 0 ? psiMethod.getParameterList().getParameters()[parameterIndex] : psiMethod,
                host, languageId);
        }
        PsiClass containingClass = psiMethod.getContainingClass();
        assert containingClass != null;
        PsiModifierList classModifiers = containingClass.getModifierList();
        if (classModifiers != null && (classModifiers.hasModifierProperty(PsiModifier.PRIVATE) || classModifiers.hasModifierProperty(PsiModifier.PACKAGE_LOCAL))) {
            return doAddLanguageAnnotation(project, parameterIndex >= 0 ? psiMethod.getParameterList().getParameters()[parameterIndex] : psiMethod,
                host, languageId);
        }

        String className = containingClass.getQualifiedName();
        assert className != null;
        MethodParameterInjection injection = new MethodParameterInjection();
        injection.setInjectedLanguageId(languageId);
        injection.setClassName(className);
        MethodInfo info = createMethodInfo(psiMethod);
        if (parameterIndex < 0) {
            info.setReturnFlag(true);
        }
        else {
            info.getParamFlags()[parameterIndex] = true;
        }
        injection.setMethodInfos(Collections.singletonList(info));
        injection.generatePlaces();
        doEditInjection(project, injection, psiMethod);
        return true;
    }

    static int findParameterIndex( PsiElement target, PsiExpressionList parent) {
        int idx = Arrays.<PsiElement>asList(parent.getExpressions()).indexOf(target);
        return idx < 0 ? -2 : idx;
    }

    @Nullable
    static PsiMethod findPsiMethod( PsiElement parent) {
        if (parent instanceof PsiNameValuePair) {
            PsiAnnotation annotation = PsiTreeUtil.getParentOfType(parent, PsiAnnotation.class);
            if (annotation != null) {
                PsiJavaCodeReferenceElement referenceElement = annotation.getNameReferenceElement();
                if (referenceElement != null) {
                    PsiElement resolved = referenceElement.resolve();
                    if (resolved != null) {
                        String name = ((PsiNameValuePair) parent).getName();
                        PsiMethod[] methods = ((PsiClass) resolved).findMethodsByName(name == null ? PsiAnnotation.DEFAULT_REFERENCED_METHOD_NAME : name, false);
                        if (methods.length == 1) {
                            return methods[0];
                        }
                    }
                }
            }
        }
        PsiMethod first;
        if (parent.getParent() instanceof PsiCallExpression) {
            first = ((PsiCallExpression) parent.getParent()).resolveMethod();
        }
        else {
            first = PsiTreeUtil.getParentOfType(parent, PsiMethod.class, false);
        }
        if (first == null || first.getContainingClass() == null) {
            return null;
        }
        LinkedList<PsiMethod> methods = new LinkedList<PsiMethod>();
        methods.add(first);
        while (!methods.isEmpty()) {
            PsiMethod method = methods.removeFirst();
            PsiClass psiClass = method.getContainingClass();
            if (psiClass != null && psiClass.getQualifiedName() != null) {
                return method;
            }
            else {
                ContainerUtil.addAll(methods, method.findSuperMethods());
            }
        }
        return null;
    }

    private static void doEditInjection( Project project, MethodParameterInjection template, PsiMethod contextMethod) {
        Configuration configuration = InjectorUtils.getEditableInstance(project);
        BaseInjection baseTemplate = new BaseInjection(template.getSupportId()).copyFrom(template);
        MethodParameterInjection allMethodParameterInjection = createFrom(project, baseTemplate, contextMethod, true);
        // find existing injection for this class.
        BaseInjection originalInjection = configuration.findExistingInjection(allMethodParameterInjection);
        MethodParameterInjection methodParameterInjection;
        if (originalInjection == null) {
            methodParameterInjection = template;
        }
        else {
            BaseInjection originalCopy = originalInjection.copy();
            InjectionPlace currentPlace = template.getInjectionPlaces()[0];
            originalCopy.mergeOriginalPlacesFrom(template, true);
            originalCopy.setPlaceEnabled(currentPlace.getText(), true);
            methodParameterInjection = createFrom(project, originalCopy, contextMethod, false);
        }

        InjectionEditorService.getInstance().showDialog(null, project, methodParameterInjection).whenComplete((edited, t) -> {
            if (t != null) {
                return;
            }

            BaseInjection newInjection = new BaseInjection(edited.getSupportId()).copyFrom(edited);
            if (originalInjection != null) {
                newInjection.mergeOriginalPlacesFrom(originalInjection, true);
            }
            configuration.replaceInjectionsWithUndo(
                project, Collections.singletonList(newInjection),
                ContainerUtil.createMaybeSingletonList(originalInjection),
                Collections.<PsiElement>emptyList());
        });
    }

    private static void collectInjections(PsiLiteralExpression host,
                                          Configuration configuration,
                                          JavaLanguageInjectionSupport support,
                                          final HashMap<BaseInjection, Pair<PsiMethod, Integer>> injectionsMap,
                                          final ArrayList<PsiElement> annotations) {
        new ConcatenationInjector.InjectionProcessor(configuration, support, host) {

            @Override
            protected boolean processCommentInjectionInner(PsiVariable owner, PsiElement comment, BaseInjection injection) {
                ContainerUtil.addAll(annotations, comment);
                return true;
            }

            @Override
            protected boolean processAnnotationInjectionInner(PsiModifierListOwner owner, PsiAnnotation[] annos) {
                ContainerUtil.addAll(annotations, annos);
                return true;
            }

            @Override
            protected boolean processXmlInjections(BaseInjection injection, PsiModifierListOwner owner, PsiMethod method, int paramIndex) {
                injectionsMap.put(injection, Pair.create(method, paramIndex));
                return true;
            }
        }.processInjections();
    }

    private static MethodParameterInjection createFrom( Project project,
                                                       BaseInjection injection,
                                                       PsiMethod contextMethod,
                                                       boolean includeAllPlaces) {
        PsiClass[] classes;
        String className;
        if (contextMethod != null) {
            PsiClass psiClass = contextMethod.getContainingClass();
            className = psiClass == null ? "" : StringUtil.notNullize(psiClass.getQualifiedName());
            classes = psiClass == null ? PsiClass.EMPTY_ARRAY : new PsiClass[]{psiClass};
        }
        else {
            String found = null;
            Pattern pattern = Pattern.compile(".*definedInClass\\(\"([^\"]*)\"\\)+");
            for (InjectionPlace place : injection.getInjectionPlaces()) {
                Matcher matcher = pattern.matcher(place.getText());
                if (matcher.matches()) {
                    found = matcher.group(1);
                }
            }
            if (found == null) {
                // hack to guess at least the class name
                Matcher matcher = ourPresentationPattern.matcher(injection.getDisplayName());
                if (matcher.matches()) {
                    String pkg = matcher.group(2);
                    found = pkg.substring(1, pkg.length() - 1) + "." + matcher.group(1);
                }
            }
            classes = found != null && project.isInitialized() ? JavaPsiFacade.getInstance(project).findClasses(found, GlobalSearchScope
                .allScope(project)) : PsiClass.EMPTY_ARRAY;
            className = StringUtil.notNullize(classes.length == 0 ? found : classes[0].getQualifiedName());
        }
        MethodParameterInjection result = new MethodParameterInjection();
        result.copyFrom(injection);
        result.setInjectionPlaces(InjectionPlace.EMPTY_ARRAY);
        result.setClassName(className);
        ArrayList<MethodInfo> infos = new ArrayList<MethodInfo>();
        if (classes.length > 0) {
            Set<String> visitedSignatures = new HashSet<String>();
            PatternCompiler<PsiElement> compiler = injection.getCompiler();
            for (PsiClass psiClass : classes) {
                for (PsiMethod method : psiClass.getMethods()) {
                    PsiModifierList modifiers = method.getModifierList();
                    if (modifiers.hasModifierProperty(PsiModifier.PRIVATE) || modifiers.hasModifierProperty(PsiModifier.PACKAGE_LOCAL)) {
                        continue;
                    }
                    boolean add = false;
                    MethodInfo methodInfo = createMethodInfo(method);
                    if (!visitedSignatures.add(methodInfo.getMethodSignature())) {
                        continue;
                    }
                    if (isInjectable(method.getReturnType(), method.getProject())) {
                        int parameterIndex = -1;
                        int index = ArrayUtil.find(injection.getInjectionPlaces(), new InjectionPlace(
                            compiler.compileElementPattern(getPatternStringForJavaPlace(method, parameterIndex)), true));
                        InjectionPlace place = index > -1 ? injection.getInjectionPlaces()[index] : null;
                        methodInfo.setReturnFlag(place != null && place.isEnabled() || includeAllPlaces);
                        add = true;
                    }
                    PsiParameter[] parameters = method.getParameterList().getParameters();
                    for (int i = 0; i < parameters.length; i++) {
                        PsiParameter p = parameters[i];
                        if (isInjectable(p.getType(), p.getProject())) {
                            int index = ArrayUtil.find(injection.getInjectionPlaces(),
                                new InjectionPlace(compiler.compileElementPattern(getPatternStringForJavaPlace(method, i)),
                                    true));
                            InjectionPlace place = index > -1 ? injection.getInjectionPlaces()[index] : null;
                            methodInfo.getParamFlags()[i] = place != null && place.isEnabled() || includeAllPlaces;
                            add = true;
                        }
                    }
                    if (add) {
                        infos.add(methodInfo);
                    }
                }
            }
        }
        else {
            // todo tbd
            //for (InjectionPlace place : injection.getInjectionPlaces()) {
            //  final Matcher matcher = pattern.matcher(place.getText());
            //  if (matcher.matches()) {
            //
            //  }
            //}
        }
        result.setMethodInfos(infos);
        result.generatePlaces();
        return result;
    }

    public static String getPatternStringForJavaPlace( PsiMethod method, int parameterIndex) {
        PsiClass psiClass = method.getContainingClass();
        String className = psiClass == null ? "" : StringUtil.notNullize(psiClass.getQualifiedName());
        String signature = createMethodInfo(method).getMethodSignature();
        return MethodParameterInjection.getPatternStringForJavaPlace(method.getName(), getParameterTypesString(signature), parameterIndex, className);
    }

    @Override
    public List<InjectionTemplate> getTemplates() {
        return List.of(new InjectionTemplate(
            JavaInjectionLocalize.injectionTemplateParameter(),
            PlatformIconGroup.nodesParameter(),
            MethodParameterInjection::new
        ));
    }

    @Override
    @RequiredUIAccess
    public InjectionForm<?> createForm(Project project, BaseInjection injection) {
        return injection instanceof MethodParameterInjection methodParameterInjection
            ? new MethodParameterInjectionForm(project, methodParameterInjection)
            : super.createForm(project, injection);
    }

    @Override
    @RequiredReadAction
    public BaseInjection startEditing(Project project, BaseInjection injection) {
        MethodParameterInjection methodParameterInjection = createFrom(project, injection, null, false);
        // without a class there are no methods to choose from, only patterns
        return methodParameterInjection.getClassName().isEmpty() ? super.startEditing(project, injection) : methodParameterInjection;
    }

    @Override
    @RequiredReadAction
    public BaseInjection finishEditing(Project project, BaseInjection edited, @Nullable BaseInjection original) {
        if (!(edited instanceof MethodParameterInjection)) {
            return super.finishEditing(project, edited, original);
        }

        BaseInjection result = new BaseInjection(edited.getSupportId()).copyFrom(edited);
        if (original != null) {
            // the methods of a class which is not there could not be shown, their places stay as they are
            boolean mergeEnabled = !project.isInitialized()
                || JavaPsiFacade.getInstance(project)
                .findClass(createFrom(project, original, null, false).getClassName(), GlobalSearchScope.allScope(project)) == null;
            result.mergeOriginalPlacesFrom(original, mergeEnabled);
        }
        return result;
    }

    private final static Pattern ourPresentationPattern = Pattern.compile("(.+)(\\(\\S+(?:\\.\\S+)+\\))");

    @Override
    public void setupPresentation(BaseInjection injection, TextItemPresentation presentation) {
        Matcher matcher = ourPresentationPattern.matcher(StringUtil.notNullize(injection.getDisplayName()));
        if (matcher.matches()) {
            presentation.append(matcher.group(1));
            presentation.append(matcher.group(2), TextAttribute.GRAYED);
        }
        else {
            super.setupPresentation(injection, presentation);
        }
    }

    @Override
    public @Nullable String getHelpId(BaseInjection injection) {
        return "reference.settings.injection.language.injection.settings.java.parameter";
    }
}
