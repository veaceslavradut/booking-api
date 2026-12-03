package dev.radut.booking;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import jakarta.persistence.Entity;
import org.springframework.data.repository.Repository;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RestController;

/** Enforces the controller → service → repository layering. */
@AnalyzeClasses(
    packages = "dev.radut.booking",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  private static final String CONTROLLER = "..controller..";
  private static final String SERVICE = "..service..";
  private static final String REPOSITORY = "..repository..";
  private static final String DOMAIN = "..domain..";
  private static final String DTO = "..dto..";

  @ArchTest
  static final ArchRule layersAreRespected =
      layeredArchitecture()
          .consideringOnlyDependenciesInLayers()
          .withOptionalLayers(true)
          .layer("Controller")
          .definedBy(CONTROLLER)
          .layer("Service")
          .definedBy(SERVICE)
          .layer("Repository")
          .definedBy(REPOSITORY)
          .whereLayer("Controller")
          .mayNotBeAccessedByAnyLayer()
          .whereLayer("Service")
          .mayOnlyBeAccessedByLayers("Controller")
          .whereLayer("Repository")
          .mayOnlyBeAccessedByLayers("Service");

  @ArchTest
  static final ArchRule controllersDoNotUseRepositories =
      noClasses()
          .that()
          .resideInAPackage(CONTROLLER)
          .should()
          .dependOnClassesThat()
          .resideInAPackage(REPOSITORY);

  @ArchTest
  static final ArchRule entitiesDoNotLeakIntoTheApi =
      noClasses()
          .that()
          .resideInAnyPackage(CONTROLLER, DTO)
          .should()
          .dependOnClassesThat()
          .areAnnotatedWith(Entity.class);

  @ArchTest
  static final ArchRule restControllersLiveInControllerPackage =
      classes().that().areAnnotatedWith(RestController.class).should().resideInAPackage(CONTROLLER);

  @ArchTest
  static final ArchRule servicesLiveInServicePackage =
      classes().that().areAnnotatedWith(Service.class).should().resideInAPackage(SERVICE);

  @ArchTest
  static final ArchRule repositoriesLiveInRepositoryPackage =
      classes()
          .that()
          .areAssignableTo(Repository.class)
          .and()
          .areInterfaces()
          .should()
          .resideInAPackage(REPOSITORY);

  /** The parsers see only their own types; the service maps them to the catalog. */
  @ArchTest
  static final ArchRule assistantParsersAreSelfContained =
      noClasses()
          .that()
          .resideInAPackage("..assistant..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              app("controller"), app("service"), app("repository"), app("domain"), app("dto"));

  /** Payment adapters may use domain enums, but never call back into the application. */
  @ArchTest
  static final ArchRule paymentAdaptersDoNotCallTheApplication =
      noClasses()
          .that()
          .resideInAPackage("..payment..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(app("controller"), app("service"), app("repository"), app("dto"));

  /** A package of this application; "..service.." alone would also match com.stripe.service. */
  private static String app(String layer) {
    return "dev.radut.booking." + layer + "..";
  }

  @ArchTest
  static final ArchRule entitiesLiveInDomainPackage =
      classes().that().areAnnotatedWith(Entity.class).should().resideInAPackage(DOMAIN);

  @ArchTest
  static final ArchRule domainDoesNotDependOnOuterLayers =
      noClasses()
          .that()
          .resideInAPackage(DOMAIN)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(CONTROLLER, DTO);

  @ArchTest static final ArchRule noFieldInjection = NO_CLASSES_SHOULD_USE_FIELD_INJECTION;

  @ArchTest static final ArchRule noJavaUtilLogging = NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;

  @ArchTest static final ArchRule noStandardStreams = NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
}
