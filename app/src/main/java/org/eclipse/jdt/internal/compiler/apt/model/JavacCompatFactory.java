package org.eclipse.jdt.internal.compiler.apt.model;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.PackageElement;

import org.eclipse.jdt.internal.compiler.apt.dispatch.BaseProcessingEnvImpl;
import org.eclipse.jdt.internal.compiler.lookup.Binding;
import org.eclipse.jdt.internal.compiler.lookup.PackageBinding;

/**
 * javac compatibility for ECJ's annotation-processing model (installed by ProcessorHost.init).
 *
 * Annotation processors are written and tested against javac. In javac {@code PackageElement.toString()} is the
 * qualified name ("com.example"); ECJ returns "package com.example". Processors use it to build package names
 * (for example Glide: {@code appModule.getEnclosingElement().toString()}), so ECJ's value produced generated files
 * called "package com/example/GlideApp.java" with "package package com.example;" inside.
 *
 * This class lives in ECJ's package because PackageElementImpl's constructor is package-private. It is a thin subclass:
 * everything else (equality, enclosed elements, annotations) is ECJ's own behaviour.
 */
public final class JavacCompatFactory extends Factory {

    private final BaseProcessingEnvImpl env;

    public JavacCompatFactory(BaseProcessingEnvImpl env) {
        super(env);
        this.env = env;
    }

    @Override public PackageElement newPackageElement(PackageBinding binding) {
        return new JavacPackageElement(env, binding);
    }

    @Override public Element newElement(Binding binding) {
        if (binding instanceof PackageBinding) return newPackageElement((PackageBinding) binding);
        return super.newElement(binding);
    }

    @Override public Element newElement(Binding binding, ElementKind kind) {
        if (binding instanceof PackageBinding) return newPackageElement((PackageBinding) binding);
        return super.newElement(binding, kind);
    }

    /** PackageElement whose toString() matches javac. */
    static final class JavacPackageElement extends PackageElementImpl {
        JavacPackageElement(BaseProcessingEnvImpl env, PackageBinding binding) {
            super(env, binding);
        }

        @Override public String toString() {
            return isUnnamed() ? "unnamed package" : getQualifiedName().toString();
        }
    }
}
