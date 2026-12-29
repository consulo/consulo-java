package com.intellij.java.debugger.impl;

import com.intellij.java.debugger.engine.evaluation.CodeFragmentFactory;
import com.intellij.java.debugger.engine.evaluation.TextWithImports;
import com.intellij.java.debugger.impl.engine.evaluation.TextWithImportsImpl;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import consulo.application.ReadAction;
import consulo.document.Document;
import consulo.execution.debug.XDebuggerUtil;
import consulo.execution.debug.XSourcePosition;
import consulo.execution.debug.breakpoint.XExpression;
import consulo.execution.debug.evaluation.EvaluationMode;
import consulo.execution.debug.evaluation.XDebuggerEditorsProviderBase;
import consulo.language.Language;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.project.Project;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;

public class JavaDebuggerEditorsProvider extends XDebuggerEditorsProviderBase
{
	@Override
	public FileType getFileType()
	{
		return JavaFileType.INSTANCE;
	}

	@Override
	protected PsiFile createExpressionCodeFragment(Project project, String text, @Nullable PsiElement context, boolean isPhysical)
	{
		return JavaCodeFragmentFactory.getInstance(project).createExpressionCodeFragment(text, context, null, isPhysical);
	}

	@Override
	public Collection<Language> getSupportedLanguages(Project project, @Nullable XSourcePosition sourcePosition)
	{
		if(sourcePosition != null)
		{
			PsiElement context = getContextElement(sourcePosition.getFile(), sourcePosition.getOffset(), project);
			Collection<Language> res = new ArrayList<Language>();
			for(CodeFragmentFactory factory : DebuggerUtilsEx.getCodeFragmentFactories(context))
			{
				res.add(factory.getFileType().getLanguage());
			}
			return res;
		}
		return Collections.emptyList();
	}

	@Override
	public XExpression createExpression(Project project, Document document, @Nullable String languageId, EvaluationMode mode)
	{
		PsiFile psiFile = ReadAction.compute(() -> PsiDocumentManager.getInstance(project).getPsiFile(document));
		if(psiFile instanceof JavaCodeFragment fragment)
		{
			// the text of the fragment is behind the document until the document is committed
			return XDebuggerUtil.getInstance().createExpression(document.getText(), languageId, fragment.importsToString(), mode);
		}
		return super.createExpression(project, document, languageId, mode);
	}

	@Override
	protected PsiFile createExpressionCodeFragment(Project project, XExpression expression, @Nullable PsiElement context, boolean isPhysical)
	{
		TextWithImports text = TextWithImportsImpl.fromXExpression(expression);
		if(text != null && context != null)
		{
			CodeFragmentFactory factory = DebuggerUtilsEx.findAppropriateCodeFragmentFactory(text, context);
			JavaCodeFragment codeFragment = factory.createPresentationCodeFragment(text, context, project);
			codeFragment.forceResolveScope(GlobalSearchScope.allScope(project));

			PsiClass contextClass = PsiTreeUtil.getNonStrictParentOfType(context, PsiClass.class);
			if(contextClass != null)
			{
				PsiClassType contextType = JavaPsiFacade.getInstance(codeFragment.getProject()).getElementFactory().createType(contextClass);
				codeFragment.setThisType(contextType);
			}
			return codeFragment;
		}
		else
		{
			PsiFile file = super.createExpressionCodeFragment(project, expression, context, isPhysical);
			if(text != null && file instanceof JavaCodeFragment fragment && !StringUtil.isEmpty(text.getImports()))
			{
				fragment.addImportsFromString(text.getImports());
			}
			return file;
		}
	}
}
