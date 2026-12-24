package com.cymbalvault;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

/** Rules apply to every top-level package, so new bounded contexts are covered automatically. */
@AnalyzeClasses(packages = "com.cymbalvault", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  private static final String ROOT = "com.cymbalvault.";

  @ArchTest
  static final ArchRule domainIsFrameworkFree =
      classes()
          .that()
          .resideInAnyPackage("..domain..", "..api..")
          .should()
          .onlyDependOnClassesThat()
          .resideInAnyPackage("java..", "com.cymbalvault..domain..", "com.cymbalvault..api..");

  @ArchTest
  static final ArchRule applicationDoesNotKnowAdapters =
      noClasses()
          .that()
          .resideInAPackage("..application..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "..infrastructure..",
              "..presentation..",
              "jakarta.persistence..",
              "org.springframework.web..",
              "org.springframework.data..",
              "org.springframework.jdbc..");

  @ArchTest
  static final ArchRule presentationDoesNotTouchPersistence =
      noClasses()
          .that()
          .resideInAPackage("..presentation..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("..infrastructure..");

  @ArchTest
  static final ArchRule modulesHaveNoCycles =
      slices().matching("com.cymbalvault.(*)..").should().beFreeOfCycles();

  @ArchTest
  static final ArchRule modulesMeetOnlyThroughTheirApi =
      classes()
          .that(resideInAPackage("com.cymbalvault.*.."))
          .should(useOtherModulesOnlyThroughTheirApi());

  @ArchTest
  static final ArchRule sharedKernelKnowsNoModule =
      noClasses()
          .that()
          .resideInAPackage("com.cymbalvault.shared..")
          .should()
          .dependOnClassesThat(
              describe(
                  "belong to a module",
                  target -> !module(target).isEmpty() && !module(target).equals("shared")));

  private static ArchCondition<JavaClass> useOtherModulesOnlyThroughTheirApi() {
    return new ArchCondition<>("use other modules only through their api package") {
      @Override
      public void check(JavaClass origin, ConditionEvents events) {
        for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
          JavaClass target = dependency.getTargetClass();
          String targetModule = module(target);
          boolean internal =
              targetModule.isEmpty()
                  || targetModule.equals("shared")
                  || targetModule.equals(module(origin));
          boolean viaApi = target.getPackageName().startsWith(ROOT + targetModule + ".api");
          if (!internal && !viaApi) {
            events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
          }
        }
      }
    };
  }

  /** The first package segment below the root, or empty for classes outside any module. */
  private static String module(JavaClass type) {
    String name = type.getPackageName();
    return name.startsWith(ROOT) ? name.substring(ROOT.length()).split("\\.")[0] : "";
  }
}
