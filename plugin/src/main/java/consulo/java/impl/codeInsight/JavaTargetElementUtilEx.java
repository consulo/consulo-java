package consulo.java.impl.codeInsight;

import com.intellij.java.indexing.search.searches.ClassInheritorsSearch;
import com.intellij.java.language.impl.psi.impl.light.LightRecordCanonicalConstructor;
import com.intellij.java.language.impl.psi.impl.light.LightRecordMember;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.augment.PsiExtensionMethod;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.ReadAction;
import consulo.codeEditor.Editor;
import consulo.language.editor.TargetElementUtil;
import consulo.language.editor.TargetElementUtilExtender;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.*;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.xml.language.psi.XmlAttribute;
import consulo.xml.language.psi.XmlAttributeValue;
import consulo.xml.language.psi.XmlTag;
import consulo.xml.language.psi.XmlText;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;

/**
 * @author VISTALL
 * @since 2015-04-20
 */
@ExtensionImpl
public class JavaTargetElementUtilEx implements TargetElementUtilExtender {
  private static class PsiElementFindProcessor<T extends PsiElement> implements Predicate<T> {
    private final T myElement;

    public PsiElementFindProcessor(T t) {
      myElement = t;
    }

    @Override
    public boolean test(T t) {
      return !myElement.getManager().areElementsEquivalent(myElement, t);
    }
  }

  public static final String NEW_AS_CONSTRUCTOR = "new as constructor";
  public static final String THIS_ACCEPTED = "this accepted";
  public static final String SUPER_ACCEPTED = "super accepted";

  @Override
  public void collectAllAccepted(Set<String> set) {
    set.add(NEW_AS_CONSTRUCTOR);
    set.add(THIS_ACCEPTED);
    set.add(SUPER_ACCEPTED);
  }

  @Override
  public void collectDefinitionSearchFlags(Set<String> set) {
    set.add(THIS_ACCEPTED);
    set.add(SUPER_ACCEPTED);
  }

  @Override
  public void collectReferenceSearchFlags(Set<String> set) {
    set.add(NEW_AS_CONSTRUCTOR);
  }

  @Override
  public boolean isAcceptableReferencedElement(PsiElement element, PsiElement referenceOrReferencedElement) {
    return !isEnumConstantReference(element, referenceOrReferencedElement);
  }

  private static boolean isEnumConstantReference(PsiElement element, PsiElement referenceOrReferencedElement) {
    return element != null &&
        element.getParent() instanceof PsiEnumConstant &&
        referenceOrReferencedElement instanceof PsiMethod &&
        ((PsiMethod) referenceOrReferencedElement).isConstructor();
  }

  @Override
  public boolean acceptImplementationForReference(PsiReference reference, PsiElement element) {
    if (reference instanceof PsiReferenceExpression ref && element instanceof PsiMember member) {
      return ReadAction.compute(() -> {
        PsiClass containingClass = member.getContainingClass();
        PsiExpression expression = ref.getQualifierExpression();
        PsiClass psiClass;
        if (expression != null) {
          psiClass = PsiUtil.resolveClassInType(expression.getType());
        } else {
          if (element instanceof PsiClass elemClass) {
            psiClass = elemClass;
            if (reference.resolve() instanceof PsiClass resolvedClass) {
              containingClass = resolvedClass;
            }
          } else {
            psiClass = PsiTreeUtil.getParentOfType(ref, PsiClass.class);
          }
        }

        if (containingClass == null && psiClass == null) {
          return true;
        }
        if (containingClass != null) {
          PsiElementFindProcessor<PsiClass> processor1 = new PsiElementFindProcessor<>(containingClass);
          while (psiClass != null) {
            if (!processor1.test(psiClass)
                || !ClassInheritorsSearch.search(containingClass).forEach(new PsiElementFindProcessor<>(psiClass))
                || !ClassInheritorsSearch.search(psiClass).forEach(processor1)) {
              return true;
            }
            psiClass = psiClass.getContainingClass();
          }
        }
        return false;
      });
    }
    return true;
  }

  @Override
  public boolean includeSelfInGotoImplementation(PsiElement element) {
    return !(element instanceof PsiModifierListOwner owner) || !owner.hasModifierProperty(PsiModifier.ABSTRACT);
  }

  @Nullable
  @Override
  public PsiElement getGotoDeclarationTarget(PsiElement element, PsiElement navElement) {
    if (navElement == element
      && element instanceof PsiCompiledElement
      && element instanceof PsiMethod method
      && method.isConstructor()
      && method.getParameterList().getParametersCount() == 0) {
      PsiClass aClass = method.getContainingClass();
      PsiElement navClass = aClass.getNavigationElement();
      if (aClass != navClass) {
        return navClass;
      }
    }
    return null;
  }

  @Override
  @RequiredReadAction
  public @Nullable Collection<PsiElement> getTargetCandidates(PsiReference reference) {
    if (reference.getElement().getParent() instanceof PsiCallExpression callExpr) {
      boolean allowStatics = false;
      PsiExpression qualifier = switch (callExpr) {
        case PsiMethodCallExpression call -> call.getMethodExpression().getQualifierExpression();
        case PsiNewExpression newExpr -> newExpr.getQualifier();
        default -> null;
      };
      if (qualifier == null) {
        allowStatics = true;
      } else if (qualifier instanceof PsiJavaCodeReferenceElement codeRef) {
        PsiElement referee = codeRef.advancedResolve(true).getElement();
        if (referee instanceof PsiClass) {
          allowStatics = true;
        }
      }
      PsiResolveHelper helper = JavaPsiFacade.getInstance(callExpr.getProject()).getResolveHelper();
      PsiElement[] candidates = PsiUtil.mapElements(helper.getReferencedMethodCandidates(callExpr, false));
      Collection<PsiElement> methods = new LinkedHashSet<>();
      for (PsiElement candidate1 : candidates) {
        PsiMethod candidate = (PsiMethod) candidate1;
        if (candidate.isStatic() && !allowStatics) {
          continue;
        }
        List<PsiMethod> supers = Arrays.asList(candidate.findSuperMethods());
        if (supers.isEmpty()) {
          methods.add(candidate);
        } else {
          methods.addAll(supers);
        }
      }
      return methods;
    }
    return null;
  }

  
  @Override
  @RequiredReadAction
  public @Nullable PsiElement modifyReferenceOrReferencedElement(@Nullable PsiElement refElement,
                                                       PsiFile file,
                                                       Editor editor,
                                                       Set<String> flags,
                                                       int offset) {
    PsiReference ref = null;
    if (refElement == null) {
      ref = TargetElementUtil.findReference(editor, offset);
      if (ref instanceof PsiJavaReference javaRef) {
        refElement = javaRef.advancedResolve(true).getElement();
      }
    }

    if (refElement != null) {
      if (flags.contains(NEW_AS_CONSTRUCTOR)) {
        if (ref == null) {
          ref = TargetElementUtil.findReference(editor, offset);
        }
        if (ref != null) {
          PsiElement parent = ref.getElement().getParent();
          if (parent instanceof PsiAnonymousClass) {
            parent = parent.getParent();
          }
          if (parent instanceof PsiNewExpression newExpr) {
            PsiMethod constructor = newExpr.resolveConstructor();
            if (constructor != null) {
              refElement = constructor;
            } else if (refElement instanceof PsiClass psiClass && psiClass.getConstructors().length > 0) {
              return null;
            }
          }
        }
      }

      if (refElement instanceof PsiMirrorElement) {
        return ((PsiMirrorElement) refElement).getPrototype();
      }

      if (refElement instanceof PsiClass psiClass) {
        PsiFile containingFile = refElement.getContainingFile();
        if (containingFile != null && containingFile.getVirtualFile() == null) { // in mirror file of compiled class
          String qualifiedName = psiClass.getQualifiedName();
          if (qualifiedName == null) return null;
          return JavaPsiFacade.getInstance(refElement.getProject()).findClass(qualifiedName, refElement.getResolveScope());
        }
      }

      if (refElement instanceof PsiExtensionMethod extMethod) {
        refElement = extMethod.getTargetMethod();
      }

      if (refElement instanceof LightRecordMember recordMember) {
        return recordMember.getRecordComponent();
      }

      if (refElement instanceof LightRecordCanonicalConstructor canonicalConstructor) {
        return canonicalConstructor.getContainingClass();
      }
    }
    return refElement;
  }

  @Nullable
  @Override
  public PsiElement modifyTargetElement(PsiElement element, Set<String> flags) {
    if (element instanceof PsiKeyword) {
      if (element.getParent() instanceof PsiThisExpression thisExpr) {
        if (flags.contains(THIS_ACCEPTED) && thisExpr.getType() instanceof PsiClassType classType) {
          return classType.resolve();
        }
        return null;
      }

      if (element.getParent() instanceof PsiSuperExpression superExpr) {
        if (flags.contains(SUPER_ACCEPTED) && superExpr.getType() instanceof PsiClassType classType) {
          return classType.resolve();
        }
        return null;
      }
    }
    return null;
  }

  @Override
  @RequiredReadAction
  public @Nullable PsiElement adjustElement(Editor editor, Set<String> flags, PsiElement element, PsiElement contextElement) {
    if (element != null) {
      if (element instanceof PsiAnonymousClass anonymousClass) {
        return anonymousClass.getBaseClassType().resolve();
      }
      return element;
    }
    if (contextElement == null) {
      return null;
    }
    PsiElement parent = contextElement.getParent();
    if (parent instanceof XmlText || parent instanceof XmlAttributeValue) {
      return TargetElementUtil.findTargetElement(editor, flags, parent.getParent().getTextRange().getStartOffset() + 1);
    } else if (parent instanceof XmlTag || parent instanceof XmlAttribute) {
      return TargetElementUtil.findTargetElement(editor, flags, parent.getTextRange().getStartOffset() + 1);
    }
    return null;
  }

  @Nullable
  @Override
  @RequiredReadAction
  public PsiElement adjustReference(PsiReference ref) {
    return ref.getElement().getParent() instanceof PsiMethodCallExpression call ? call : null;
  }

  @Override
  @RequiredReadAction
  public @Nullable PsiElement getNamedElement(PsiElement element) {
    PsiElement parent = element.getParent();
    if (element instanceof PsiIdentifier) {
      if (parent instanceof PsiClass psiClass && element.equals(psiClass.getNameIdentifier())) {
        return parent;
      } else if (parent instanceof PsiVariable variable && element.equals(variable.getNameIdentifier())) {
        return parent;
      } else if (parent instanceof PsiMethod method && element.equals(method.getNameIdentifier())) {
        return parent;
      } else if (parent instanceof PsiLabeledStatement labeledStatement && element.equals(labeledStatement.getLabelIdentifier())) {
        return parent;
      }
    } else if ((parent = PsiTreeUtil.getParentOfType(element, PsiNamedElement.class, false)) != null) {
      // A bit hacky depends on navigation offset correctly overridden
      if (parent.getTextOffset() == element.getTextRange().getStartOffset()
          && !(parent instanceof XmlAttribute)
          && !(parent instanceof PsiFile file && InjectedLanguageManager.getInstance(file.getProject()).isInjectedFragment(file))) {
        return parent;
      }
    }
    return null;
  }

  @RequiredReadAction
  public static @Nullable PsiReferenceExpression findReferenceExpression(Editor editor) {
    PsiReference ref = TargetElementUtil.findReference(editor);
    return ref instanceof PsiReferenceExpression ? (PsiReferenceExpression) ref : null;
  }
}
