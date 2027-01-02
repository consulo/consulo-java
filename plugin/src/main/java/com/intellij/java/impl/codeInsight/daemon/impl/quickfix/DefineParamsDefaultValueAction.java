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
package com.intellij.java.impl.codeInsight.daemon.impl.quickfix;

import com.intellij.java.impl.codeInsight.intention.impl.ParameterClassMember;
import com.intellij.java.impl.refactoring.util.RefactoringUtil;
import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.AllIcons;
import consulo.application.ApplicationManager;
import consulo.codeEditor.Editor;
import consulo.component.util.Iconable;
import consulo.document.RangeMarker;
import consulo.ide.impl.idea.ide.util.MemberChooser;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.generation.ClassMember;
import consulo.language.editor.hint.HintManager;
import consulo.language.editor.intention.ElementIntentionTool;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.LowPriorityAction;
import consulo.language.editor.template.Template;
import consulo.language.editor.template.TemplateBuilder;
import consulo.language.editor.template.TemplateBuilderFactory;
import consulo.language.editor.template.TextExpression;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.image.Image;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

@ExtensionImpl
public class DefineParamsDefaultValueAction extends ElementIntentionTool implements Iconable, LowPriorityAction {
  private static final Logger LOG = Logger.getInstance(DefineParamsDefaultValueAction.class);

  @Override
  public String getId() {
    return "java.DefineParamsDefaultValueAction";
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
    return JavaIntentionLocalize.defineParamsDefaultValueDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      JavaFileType.INSTANCE,
      JavaIntentionLocalize.defineParamsDefaultValueBefore(),
      JavaIntentionLocalize.defineParamsDefaultValueAfter()
    ));
  }

  @Override
  public LocalizeValue getName() {
    return LocalizeValue.localizeTODO("Generate overloaded method with default parameter values");
  }

  @Override
  public boolean startInWriteAction() {
    return false;
  }

  @Override
  public Image getIcon(int flags) {
    return AllIcons.Actions.RefactoringBulb;
  }

  @Override
  @RequiredReadAction
  protected @Nullable LocalizeValue getFixName(IntentionContext context, PsiElement element) {
    if (!JavaLanguage.INSTANCE.equals(element.getLanguage())) {
      return null;
    }
    PsiElement parent = PsiTreeUtil.getParentOfType(element, PsiMethod.class, PsiCodeBlock.class);
    if (!(parent instanceof PsiMethod)) {
      return null;
    }
    PsiMethod method = (PsiMethod) parent;
    PsiParameterList parameterList = method.getParameterList();
    if (parameterList.getParametersCount() == 0) {
      return null;
    }
    PsiClass containingClass = method.getContainingClass();
    if (containingClass == null || (containingClass.isInterface() && !PsiUtil.isLanguageLevel8OrHigher(method))) {
      return null;
    }
    return LocalizeValue.localizeTODO("Generate overloaded " + (method.isConstructor() ? "constructor" : "method") + " with default parameter values");
  }

  @Override
  protected void applyFix(IntentionContext context, PsiElement element) {
    Project project = context.project();
    Editor editor = context.editor();
    PsiParameter[] parameters = getParams(element);
    if (parameters == null || parameters.length == 0) {
      return;
    }
    PsiMethod method = (PsiMethod) parameters[0].getDeclarationScope();
    PsiMethod methodPrototype = generateMethodPrototype(method, parameters);
    PsiClass containingClass = method.getContainingClass();
    if (containingClass == null) {
      return;
    }
    PsiMethod existingMethod = containingClass.findMethodBySignature(methodPrototype, false);
    if (existingMethod != null) {
      editor.getCaretModel().moveToOffset(existingMethod.getTextOffset());
      HintManager.getInstance().showErrorHint(editor, (existingMethod.isConstructor() ? "Constructor" : "Method") + " with the chosen signature already exists");
      return;
    }

    if (!FileModificationService.getInstance().preparePsiElementForWrite(element)) {
      return;
    }

    Runnable runnable = () ->
    {
      PsiMethod prototype = (PsiMethod) containingClass.addBefore(methodPrototype, method);
      RefactoringUtil.fixJavadocsForParams(prototype, new HashSet<>(Arrays.asList(prototype.getParameterList().getParameters())));


      PsiCodeBlock body = prototype.getBody();
      String callArgs = "(" + StringUtil.join(method.getParameterList().getParameters(), psiParameter ->
      {
        if (ArrayUtil.find(parameters, psiParameter) > -1) {
          return "IntelliJIDEARulezzz";
        }
        return psiParameter.getName();
      }, ",") + ");";
      String methodCall;
      if (method.getReturnType() == null) {
        methodCall = "this";
      } else if (!PsiType.VOID.equals(method.getReturnType())) {
        methodCall = "return " + method.getName();
      } else {
        methodCall = method.getName();
      }
      LOG.assertTrue(body != null);
      body.add(JavaPsiFacade.getElementFactory(project).createStatementFromText(methodCall + callArgs, method));
      body = (PsiCodeBlock) CodeStyleManager.getInstance(project).reformat(body);
      PsiStatement stmt = body.getStatements()[0];
      PsiExpression expr;
      if (stmt instanceof PsiReturnStatement) {
        expr = ((PsiReturnStatement) stmt).getReturnValue();
      } else if (stmt instanceof PsiExpressionStatement) {
        expr = ((PsiExpressionStatement) stmt).getExpression();
      } else {
        expr = null;
      }
      if (expr instanceof PsiMethodCallExpression) {
        PsiExpression[] args = ((PsiMethodCallExpression) expr).getArgumentList().getExpressions();
        PsiExpression[] toDefaults = ContainerUtil.map2Array(parameters, PsiExpression.class, (parameter -> args[method.getParameterList().getParameterIndex(parameter)]));
        startTemplate(project, editor, toDefaults, prototype);
      }
    };
    if (startInWriteAction()) {
      runnable.run();
    } else {
      ApplicationManager.getApplication().runWriteAction(runnable);
    }
  }

  public static void startTemplate(Project project, Editor editor, PsiExpression[] argsToBeDelegated, PsiMethod delegateMethod) {
    TemplateBuilder builder = TemplateBuilderFactory.getInstance().createTemplateBuilder(delegateMethod);
    RangeMarker rangeMarker = editor.getDocument().createRangeMarker(delegateMethod.getTextRange());
    for (PsiExpression exprToBeDefault : argsToBeDelegated) {
      builder.replaceElement(exprToBeDefault, new TextExpression(""));
    }
    Template template = builder.buildTemplate();
    editor.getCaretModel().moveToOffset(rangeMarker.getStartOffset());

    PsiDocumentManager.getInstance(project).doPostponedOperationsAndUnblockDocument(editor.getDocument());
    editor.getDocument().deleteString(rangeMarker.getStartOffset(), rangeMarker.getEndOffset());

    rangeMarker.dispose();

    CreateFromUsageBaseFix.startTemplate(editor, template, project);
  }

  @Nullable
  protected PsiParameter[] getParams(PsiElement element) {
    PsiMethod method = PsiTreeUtil.getParentOfType(element, PsiMethod.class);
    assert method != null;
    PsiParameter[] parameters = method.getParameterList().getParameters();
    if (parameters.length == 1) {
      return parameters;
    }
    ParameterClassMember[] members = new ParameterClassMember[parameters.length];
    for (int i = 0; i < members.length; i++) {
      members[i] = new ParameterClassMember(parameters[i]);
    }
    PsiParameter selectedParam = PsiTreeUtil.getParentOfType(element, PsiParameter.class);
    int idx = selectedParam != null ? ArrayUtil.find(parameters, selectedParam) : -1;
    if (ApplicationManager.getApplication().isUnitTestMode()) {
      return idx >= 0 ? new PsiParameter[]{selectedParam} : null;
    }
    MemberChooser<ParameterClassMember> chooser = new MemberChooser<>(members, false, true, element.getProject());
    if (idx >= 0) {
      chooser.selectElements(new ClassMember[]{members[idx]});
    } else {
      chooser.selectElements(members);
    }
    chooser.setTitle("Choose Default Value Parameters");
    chooser.setCopyJavadocVisible(false);
    if (chooser.showAndGet()) {
      List<ParameterClassMember> elements = chooser.getSelectedElements();
      if (elements != null) {
        PsiParameter[] params = new PsiParameter[elements.size()];
        for (int i = 0; i < params.length; i++) {
          params[i] = elements.get(i).getParameter();
        }
        return params;
      }
    }
    return null;
  }

  private static PsiMethod generateMethodPrototype(PsiMethod method, PsiParameter... params) {
    PsiMethod prototype = (PsiMethod) method.copy();
    PsiCodeBlock body = prototype.getBody();
    PsiCodeBlock emptyBody = JavaPsiFacade.getElementFactory(method.getProject()).createMethodFromText("void foo(){}", prototype).getBody();
    assert emptyBody != null;
    if (body != null) {
      body.replace(emptyBody);
    } else {
      prototype.getModifierList().setModifierProperty(PsiModifier.ABSTRACT, false);
      prototype.addBefore(emptyBody, null);
    }

    PsiClass aClass = method.getContainingClass();
    if (aClass != null && aClass.isInterface() && !method.hasModifierProperty(PsiModifier.STATIC)) {
      prototype.getModifierList().setModifierProperty(PsiModifier.DEFAULT, true);
    }

    PsiParameterList parameterList = method.getParameterList();
    Arrays.sort(params, (p1, p2) ->
    {
      int parameterIndex1 = parameterList.getParameterIndex(p1);
      int parameterIndex2 = parameterList.getParameterIndex(p2);
      return parameterIndex1 > parameterIndex2 ? -1 : 1;
    });

    for (PsiParameter param : params) {
      int parameterIndex = parameterList.getParameterIndex(param);
      prototype.getParameterList().getParameters()[parameterIndex].delete();
    }
    return prototype;
  }
}
