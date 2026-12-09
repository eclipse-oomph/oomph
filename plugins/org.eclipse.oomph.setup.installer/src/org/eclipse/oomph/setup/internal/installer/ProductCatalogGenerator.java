/*
 * Copyright (c) 2015-2017 Eike Stepper (Loehne, Germany) and others.
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v2.0
 * which accompanies this distribution, and is available at
 * http://www.eclipse.org/legal/epl-v20.html
 *
 * Contributors:
 *    Eike Stepper - initial API and implementation
 */
package org.eclipse.oomph.setup.internal.installer;

import org.eclipse.oomph.base.Annotation;
import org.eclipse.oomph.base.BaseFactory;
import org.eclipse.oomph.base.util.BaseResourceFactoryImpl;
import org.eclipse.oomph.base.util.BaseUtil;
import org.eclipse.oomph.internal.setup.SetupProperties;
import org.eclipse.oomph.p2.P2Factory;
import org.eclipse.oomph.p2.Repository;
import org.eclipse.oomph.p2.RepositoryList;
import org.eclipse.oomph.p2.Requirement;
import org.eclipse.oomph.p2.VersionSegment;
import org.eclipse.oomph.p2.core.Agent;
import org.eclipse.oomph.p2.core.P2Util;
import org.eclipse.oomph.p2.impl.RequirementImpl;
import org.eclipse.oomph.p2.internal.core.AgentImpl;
import org.eclipse.oomph.setup.AnnotationConstants;
import org.eclipse.oomph.setup.CompoundTask;
import org.eclipse.oomph.setup.EclipseIniTask;
import org.eclipse.oomph.setup.Index;
import org.eclipse.oomph.setup.InstallationTask;
import org.eclipse.oomph.setup.Macro;
import org.eclipse.oomph.setup.Product;
import org.eclipse.oomph.setup.ProductCatalog;
import org.eclipse.oomph.setup.ProductVersion;
import org.eclipse.oomph.setup.RedirectionTask;
import org.eclipse.oomph.setup.Scope;
import org.eclipse.oomph.setup.SetupFactory;
import org.eclipse.oomph.setup.SetupTask;
import org.eclipse.oomph.setup.VariableChoice;
import org.eclipse.oomph.setup.VariableTask;
import org.eclipse.oomph.setup.VariableType;
import org.eclipse.oomph.setup.internal.core.SetupContext;
import org.eclipse.oomph.setup.internal.core.util.ECFURIHandlerImpl;
import org.eclipse.oomph.setup.internal.core.util.SetupCoreUtil;
import org.eclipse.oomph.setup.p2.P2Task;
import org.eclipse.oomph.setup.p2.SetupP2Factory;
import org.eclipse.oomph.util.CollectionUtil;
import org.eclipse.oomph.util.IORuntimeException;
import org.eclipse.oomph.util.IOUtil;
import org.eclipse.oomph.util.StringUtil;
import org.eclipse.oomph.util.WorkerPool;
import org.eclipse.oomph.util.XMLUtil;

import org.eclipse.emf.common.util.ECollections;
import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.common.util.EMap;
import org.eclipse.emf.common.util.TreeIterator;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.common.util.UniqueEList;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.URIConverter;
import org.eclipse.emf.ecore.util.EcoreUtil;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.equinox.app.IApplication;
import org.eclipse.equinox.app.IApplicationContext;
import org.eclipse.equinox.internal.p2.artifact.processors.pgp.PGPPublicKeyStore;
import org.eclipse.equinox.internal.p2.artifact.processors.pgp.PGPSignatureVerifier;
import org.eclipse.equinox.internal.p2.metadata.IRequiredCapability;
import org.eclipse.equinox.internal.p2.metadata.OSGiVersion;
import org.eclipse.equinox.internal.provisional.p2.repository.DefaultPGPPublicKeyService;
import org.eclipse.equinox.p2.core.ProvisionException;
import org.eclipse.equinox.p2.metadata.IArtifactKey;
import org.eclipse.equinox.p2.metadata.IInstallableUnit;
import org.eclipse.equinox.p2.metadata.IRequirement;
import org.eclipse.equinox.p2.metadata.ITouchpointData;
import org.eclipse.equinox.p2.metadata.ITouchpointInstruction;
import org.eclipse.equinox.p2.metadata.Version;
import org.eclipse.equinox.p2.metadata.VersionRange;
import org.eclipse.equinox.p2.metadata.expression.IMatchExpression;
import org.eclipse.equinox.p2.query.CompoundQueryable;
import org.eclipse.equinox.p2.query.IQuery;
import org.eclipse.equinox.p2.query.IQueryResult;
import org.eclipse.equinox.p2.query.IQueryable;
import org.eclipse.equinox.p2.query.QueryUtil;
import org.eclipse.equinox.p2.repository.ICompositeRepository;
import org.eclipse.equinox.p2.repository.IRepository;
import org.eclipse.equinox.p2.repository.artifact.ArtifactKeyQuery;
import org.eclipse.equinox.p2.repository.artifact.IArtifactDescriptor;
import org.eclipse.equinox.p2.repository.artifact.IArtifactRepository;
import org.eclipse.equinox.p2.repository.artifact.IArtifactRepositoryManager;
import org.eclipse.equinox.p2.repository.metadata.IMetadataRepository;
import org.eclipse.equinox.p2.repository.metadata.IMetadataRepositoryManager;
import org.eclipse.equinox.p2.repository.spi.PGPPublicKeyService;
import org.eclipse.osgi.signedcontent.SignedContent;
import org.eclipse.osgi.signedcontent.SignedContentFactory;
import org.eclipse.osgi.signedcontent.SignerInfo;

import org.bouncycastle.bcpg.ArmoredOutputStream;
import org.bouncycastle.openpgp.PGPPublicKey;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.ParserConfigurationException;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Base64.Encoder;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * @author Eike Stepper
 */
@SuppressWarnings({ "restriction", "nls" })
public class ProductCatalogGenerator implements IApplication
{
  private static final String JAVA_VERSION_PREFIX = "addJvmArg(jvmArg:-Dosgi.requiredJavaVersion=";

  private static final String HTTPS_PACKAGES = "https://download.eclipse.org/technology/epp/packages";

  private static final String HTTPS_PACKAGES_STAGING = "https://download.eclipse.org/technology/epp/staging/repository";

  private static final String RELEASES = "https://download.eclipse.org/releases";

  private static final String STAGING = "https://download.eclipse.org/staging/";

  private static final String ICON_URL_PREFIX = "https://www.eclipse.org/downloads/images/";

  private static final URI PACKAGES_URI = URI.createURI("https://www.eclipse.org/downloads/packages/release/");

  private static final URI ECLIPSE_PROJECT_URI = URI.createURI("https://download.eclipse.org/eclipse/updates");

  private static final String ICON_DEFAULT = ICON_URL_PREFIX + "committers.png";

  private static final Map<String, String> ICONS = new HashMap<>();

  private static final String ECLIPSE_PLATFORM_SDK_PRODUCT_IDE_ID = "org.eclipse.sdk.ide";

  private static final String ECLIPSE_PLATFORM_SDK_PRODUCT_ID = "eclipse.platform.sdk";

  private static final List<String> PRODUCT_IDS = Arrays.asList(new String[] { //
      "epp.package.java", //
      "epp.package.jee", //
      "epp.package.cpp", //
      "epp.package.embedcpp", //
      "epp.package.php", //
      "epp.package.committers", //
      "epp.package.dsl", //
      "epp.package.rcp", //
      "epp.package.modeling", //
      "epp.package.scout", //
      "org.eclipse.platform.ide", //
      ECLIPSE_PLATFORM_SDK_PRODUCT_IDE_ID, //
      "epp.package.parallel", //
      "epp.package.rust", //
      "epp.package.javascript", //
      "epp.package.testing", //
      "epp.package.reporting", //
      "epp.package.android", //
      "epp.package.automotive" //
  });

  private static final List<String> OBSOELETE_MYLYN_FEATURES = Arrays.asList(new String[] { //
      "org.eclipse.mylyn.builds.feature.group", //
      "org.eclipse.mylyn.bugzilla_feature.feature.group", //
      "org.eclipse.mylyn.context_feature.feature.group", //
      "org.eclipse.mylyn.commons.activity.feature.group", //
      "org.eclipse.mylyn.commons.feature.group", //
      "org.eclipse.mylyn.commons.notifications.feature.group", //
      "org.eclipse.mylyn.commons.repositories.feature.group", //
      "org.eclipse.mylyn.commons.repositories.http.feature.group", //
      "org.eclipse.mylyn.discovery.feature.group", //
      "org.eclipse.mylyn_feature.feature.group", //
      "org.eclipse.mylyn.git.feature.group", //
      "org.eclipse.mylyn.hudson.feature.group", //
      "org.eclipse.mylyn.commons.identity.feature.group", //
      "org.eclipse.mylyn.ide_feature.feature.group", //
      "org.eclipse.mylyn.java_feature.feature.group", //
      "org.eclipse.mylyn.monitor.feature.group", //
      "org.eclipse.mylyn.pde_feature.feature.group", //
      "org.eclipse.mylyn.team_feature.feature.group", //
      "org.eclipse.mylyn.versions.feature.group", //
  });

  private static final List<String> OBSOELETE_MYLYN_FEATURES2 = Arrays.asList(new String[] { //
      "org.eclipse.mylyn.wikitext_feature.feature.group" });

  private static final String ALL_PRODUCT_ID = "all";

  private static final List<String> SPECIAL_PRODUCT_IDS = Arrays.asList(new String[] { "org.eclipse.platform.ide" });

  private static final Set<String> EXCLUDED_IDS = new HashSet<>(Arrays.asList("epp.package.mobile"));

  private static final Pattern INSTALL_ROOTS_FILTER_PATTERN = Pattern.compile( //
      "\\(" + //
          "(" + //
          "org\\.eclipse\\.epp\\.install\\.roots=true|" + //
          "\\|\\(epp\\.package\\.[^.]+\\.install\\.mode\\.root=true\\)\\(org\\.eclipse\\.equinox\\.p2\\.install\\.mode\\.root=true\\)|" + //
          "\\|\\(org\\.eclipse\\.equinox\\.p2\\.install\\.mode\\.root=true\\)\\(org\\.eclipse\\.sdk\\.ide\\.install\\.mode\\.root=true\\)" + //
          ")" + //
          "\\)");

  private static final Pattern ARCH_OS_FILTER_PATTERN = Pattern.compile("\\(\\&\\(osgi\\.arch=([^)]+)\\)\\(osgi\\.os=([^)]+)\\)\\)");

  private static final Pattern ARCH_OS_WS_FILTER_PATTERN = Pattern.compile("\\(\\&\\(osgi\\.arch=([^)]+)\\)\\(osgi\\.os=([^)]+)\\)\\(osgi\\.ws=([^)]+)\\)\\)");

  private static final boolean IS_RANGE_NARROW = Boolean.FALSE;

  private static final String JUSTJ_JRES = "https://download.eclipse.org/justj/jres";

  private static final Set<Integer> EXCLUDED_NON_LTS_JUSTJ_VERSIONS = Set.of(12, 13, 14, 15, 16, 18, 19, 20, 22, 23, 24);

  private static final Pattern PUB = Pattern.compile("pub:([^:]+):.*");

  private static final List<String> OLD_SIGNED_ARTIFACTS = Arrays.asList(new String[] { //
      "https://download.eclipse.org/releases/2022-09/202208051000/plugins/javax.servlet.jsp_2.2.0.v201112011158.jar", //
      "https://download.eclipse.org/releases/2022-06/202206151000/plugins/com.google.inject.assistedinject_3.0.0.v201402270930.jar", //
  });

  private static final String BIRT_ALL_IN_ONE_PRODUCT_ID = "org.eclipse.birt.report.designer.all";

  private URI outputLocation;

  private String stagingTrain;

  private boolean stagingEPPLocationIsActual;

  private boolean latestReleased;

  private boolean stagingUseComposite;

  private boolean brandingNotification;

  private List<String> compositeTrains = new ArrayList<>();

  private URI stagingEPPLocation;

  private URI stagingTrainLocation;

  private URI stagingEclipePlatformLocation;

  private URI eppSiteURI;

  private boolean fakeNextRelease;

  private boolean updateCertificates;

  private final Map<String, Map<URI, Map<String, URI>>> sites = new LinkedHashMap<>();

  private final PGPPublicKeyService keyService = getKeyService();

  private final Map<String, PGPPublicKey> pgpKeys = new TreeMap<>();

  private final IMetadataRepositoryManager manager = getMetadataRepositoryManager();

  private final IArtifactRepositoryManager artifactManager = getArtifactRepositoryManager();

  private final Map<String, IMetadataRepository> eppMetaDataRepositories = new HashMap<>();

  private final Map<String, IMetadataRepository> platformMetaDataRepositories = new HashMap<>();

  private final Map<String, List<TrainAndVersion>> trainsAndVersions = new HashMap<>();

  private final Map<String, String> labels = new HashMap<>();

  private final Map<String, Product> products = new LinkedHashMap<>();

  private final Map<String, Set<IInstallableUnit>> patches = new TreeMap<>();

  private String emfRepositoryLocation;

  private final String[] TRAINS = getTrains();

  private URI eclipseBrandingNotificationURI;

  private URIConverter uriConverter;

  private Agent agent;

  @Override
  public Object start(IApplicationContext context) throws Exception
  {
    System.out.println("user.home=" + System.getProperty("user.home"));

    ResourceSet resourceSet = SetupCoreUtil.createResourceSet();
    uriConverter = resourceSet.getURIConverter();

    String[] arguments = (String[])context.getArguments().get(IApplicationContext.APPLICATION_ARGS);
    if (arguments != null)
    {
      for (int i = 0; i < arguments.length; ++i)
      {
        String option = arguments[i];
        if ("-projectCatalogUpdater".equals(option))
        {
          return new ProjectCatalogUpdater(new ArrayList<>(List.of(arguments)), resourceSet).update();
        }
        else if ("-indexNotificationUpdater".equals(option))
        {
          return new IndexNotificationUpdater(new ArrayList<>(List.of(arguments)), resourceSet, getMetadataRepositoryManager()).update();
        }
        else if ("-outputLocation".equals(option))
        {
          outputLocation = URI.createURI(arguments[++i]);
        }
        else if ("-staging".equals(option))
        {
          stagingTrain = arguments[++i];
          stagingEPPLocation = URI.createURI(arguments[++i]);
          stagingTrainLocation = URI.createURI(arguments[++i]);
          if (i + 1 < arguments.length && !arguments[i + 1].startsWith("-"))
          {
            stagingEclipePlatformLocation = URI.createURI(arguments[++i]);
          }
        }
        else if ("-actual".equals(option))
        {
          stagingEPPLocationIsActual = true;
        }
        else if ("-latestReleased".equals(option))
        {
          latestReleased = true;
        }
        else if ("-useComposite".equals(option))
        {
          if (i + 1 < arguments.length && Arrays.asList(getTrains()).contains(arguments[i + 1]))
          {
            do
            {
              compositeTrains.add(arguments[++i]);
            } while (i + 1 < arguments.length && Arrays.asList(getTrains()).contains(arguments[i + 1]));
          }
          else
          {
            stagingUseComposite = true;
          }
        }
        else if ("-patches".equals(option))
        {
          if (i + 1 < arguments.length && !arguments[i + 1].startsWith("-"))
          {
            patches.put(arguments[++i], new TreeSet<>());
          }
        }
        else if ("-brandingNotification".equals(option))
        {
          brandingNotification = true;
        }
        else if ("-siteURI".equals(option))
        {
          eppSiteURI = URI.createURI(arguments[++i]);
        }
        else if ("-fakeNextRelease".equals(option))
        {
          compositeTrains.add(getMostRecentTrain());
          fakeNextRelease = true;
        }
        else if ("-updateCertificates".equals(option))
        {
          updateCertificates = true;
        }
      }
    }

    computePatches();

    eclipseBrandingNotificationURI = URI.createURI("https://www.eclipse.org/sponsor/ide/?scope=${scope}&campaign=" + getMostRecentReleasedTrain());

    ICONS.put("reporting", ICON_URL_PREFIX + "birt-icon_48x48.png");
    ICONS.put("cpp", ICON_URL_PREFIX + "cdt.png");
    ICONS.put("automotive", ICON_URL_PREFIX + "classic.jpg");
    ICONS.put("standard", ICON_URL_PREFIX + "committers.png");
    ICONS.put("committers", ICON_URL_PREFIX + "committers.png");
    ICONS.put("android", ICON_URL_PREFIX + "committers.png");
    ICONS.put("dsl", ICON_URL_PREFIX + "dsl-package_42.png");
    ICONS.put("java", ICON_URL_PREFIX + "java.png");
    ICONS.put("jee", ICON_URL_PREFIX + "javaee.png");
    // ICONS.put("?", ICON_URL_PREFIX+"JRebel-42x42-dark.png");
    ICONS.put("modeling", ICON_URL_PREFIX + "modeling.png");
    ICONS.put("parallel", ICON_URL_PREFIX + "parallel.png");
    ICONS.put("php", ICON_URL_PREFIX + "php.png");
    ICONS.put("rcp", ICON_URL_PREFIX + "rcp.png");
    ICONS.put("scout", ICON_URL_PREFIX + "scout.jpg");
    ICONS.put("testing", ICON_URL_PREFIX + "testing.png");
    ICONS.put("mobile", ICON_URL_PREFIX + "mobile.jpg");
    ICONS.put("rust", ICON_URL_PREFIX + "corrosion.png");

    generate();

    generateBIRT();

    return null;
  }

  private void generateBIRT() throws Exception
  {
    Product product = SetupFactory.eINSTANCE.createProduct();
    product.setName("birt");
    product.setLabel("Eclipse BIRT Report Designer All-In-One");
    product.setDescription("This package provides all the tools needed to build high-quality reports quickly and easily.");

    BaseUtil.setAnnotation(product, AnnotationConstants.ANNOTATION_BRANDING_INFO, AnnotationConstants.KEY_IMAGE_URI,
        "https://raw.githubusercontent.com/eclipse-birt/birt/master/core/org.eclipse.birt.branding/images/p48.png");
    BaseUtil.setAnnotation(product, AnnotationConstants.ANNOTATION_BRANDING_INFO, AnnotationConstants.KEY_NOTIFICATION_TOOLTIP,
        "Sponsor the " + product.getLabel());
    BaseUtil.setAnnotation(product, AnnotationConstants.ANNOTATION_BRANDING_INFO, AnnotationConstants.KEY_SITE_URI,
        "https://eclipse-birt.github.io/birt-website/");

    for (String type : List.of("Release", "Milestone", "Nightly"))
    {
      URI repositoryLocation = URI.createURI("https://download.eclipse.org/birt/updates/" + type.toLowerCase() + "/latest");
      IMetadataRepository latestRepository = loadLatestRepository(manager, repositoryLocation, true);
      Version javaVersion = getRequiredJavaVersion(latestRepository, "tooling" + BIRT_ALL_IN_ONE_PRODUCT_ID);

      System.out.println("Loaded " + latestRepository.getLocation() + " -> " + javaVersion);
      for (IInstallableUnit iu : P2Util
          .asIterable(latestRepository.query(QueryUtil.createLatestQuery(QueryUtil.createIUQuery(BIRT_ALL_IN_ONE_PRODUCT_ID)), null)))
      {
        Set<String> rootInstallIUs = new TreeSet<>();
        Set<String> unresolvedRequirements = new TreeSet<>();
        for (IRequirement requirement : iu.getRequirements())
        {
          if (requirement instanceof IRequiredCapability)
          {
            IRequiredCapability capability = (IRequiredCapability)requirement;
            IMatchExpression<IInstallableUnit> filter = capability.getFilter();
            if (filter != null)
            {
              String value = RequirementImpl.formatMatchExpression(filter);
              if (value.contains("org.eclipse.equinox.p2.install.mode.root=true"))
              {
                String name = capability.getName();
                if (!name.startsWith("org.eclipse.justj.") && !name.equals("org.eclipse.oomph.setup.feature.group") && !"JavaSE".equals(name))
                {
                  Set<IInstallableUnit> resolved = latestRepository.query(QueryUtil.createLatestQuery(QueryUtil.createIUQuery(name)), null).toSet();
                  if (resolved.isEmpty())
                  {
                    unresolvedRequirements.add(name);
                  }
                  else
                  {
                    rootInstallIUs.add(name);
                  }
                }
              }
            }
          }
        }

        for (String unresolvedRequirement : unresolvedRequirements)
        {
          System.err.println("   <feature id=\"" + unresolvedRequirement + "\"/>");
        }

        Version productIUVersion = iu.getVersion();

        ProductVersion productVersion = SetupFactory.eINSTANCE.createProductVersion();
        productVersion.setName(type.toLowerCase());
        productVersion.setLabel(type + " (" + productIUVersion.getSegment(0) + '.' + productIUVersion.getSegment(1) + ')');
        productVersion.setRequiredJavaVersion(javaVersion == null ? "21" : javaVersion.toString().replaceAll("\\.0", ""));

        BaseUtil.setAnnotation(productVersion, AnnotationConstants.ANNOTATION_BRANDING_INFO, AnnotationConstants.SHORTCUT,
            product.getLabel().replaceAll(" \\(.+\\)", "").replace("/", " and ") + " - " + productVersion.getLabel().replaceAll(" \\(.+\\)", ""));

        product.getVersions().add(productVersion);

        P2Task p2Task = SetupP2Factory.eINSTANCE.createP2Task();
        p2Task.setLabel("BIRT - " + productVersion.getLabel());
        productVersion.getSetupTasks().add(p2Task);

        EList<Requirement> requirements = p2Task.getRequirements();
        requirements.add(P2Factory.eINSTANCE.createRequirement(iu.getId()));

        for (String rootInstallIU : rootInstallIUs)
        {
          requirements.add(P2Factory.eINSTANCE.createRequirement(rootInstallIU));
        }

        String configurationFilter = getConfigurationFilter(latestRepository, "tooling" + BIRT_ALL_IN_ONE_PRODUCT_ID + ".configuration");
        p2Task.getRequirements().get(0).setFilter(configurationFilter);

        EList<Repository> repositories = p2Task.getRepositories();
        repositories.add(P2Factory.eINSTANCE.createRepository(repositoryLocation.toString()));

        break;
      }
    }

    URI birtProductURI = outputLocation.trimSegments(1).appendSegment("org.eclipse.birt.product.setup");

    Resource birtProductResource = new BaseResourceFactoryImpl().createResource(birtProductURI);
    birtProductResource.getContents().add(product);
    birtProductResource.save(Collections.singletonMap(Resource.OPTION_SAVE_ONLY_IF_CHANGED, Resource.OPTION_SAVE_ONLY_IF_CHANGED_MEMORY_BUFFER));
  }

  private void updateCertificates()
  {
    BundleContext context = SetupInstallerPlugin.INSTANCE.getBundle().getBundleContext();
    ServiceReference<SignedContentFactory> contentFactoryRef = context.getServiceReference(SignedContentFactory.class);
    SignedContentFactory verifierFactory = context.getService(contentFactoryRef);
    try
    {
      Path certificatesDirectory = Path.of(outputLocation.trimSegments(1).appendSegment("certificates").toFileString());
      Files.createDirectories(certificatesDirectory);

      LOOP: for (String artifact : OLD_SIGNED_ARTIFACTS)
      {
        URI uri = URI.createURI(artifact);
        uriConverter.createInputStream(uri, null).close();
        File file = new File(ECFURIHandlerImpl.getCacheFile(uri).toFileString());
        SignedContent signedContent = verifierFactory.getSignedContent(file);
        SignerInfo[] signerInfos = signedContent.getSignerInfos();
        for (SignerInfo signerInfo : signerInfos)
        {
          Certificate[] certificateChain = signerInfo.getCertificateChain();
          for (Certificate certificate : certificateChain)
          {
            if (certificate instanceof X509Certificate)
            {
              byte[] encoded = certificate.getEncoded();
              String sha1 = PGPPublicKeyService.toHex(IOUtil.getSHA1(new ByteArrayInputStream(encoded)));

              // Path derOut = certificatesDirectory.resolve(sha1 + ".der");
              // Files.write(derOut, encoded);

              List<String> pemContent = new ArrayList<String>();
              pemContent.add("-----BEGIN CERTIFICATE-----");
              Encoder mimeEncoder = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII));
              pemContent.addAll(Arrays.asList(new String(mimeEncoder.encode(encoded), StandardCharsets.US_ASCII).split("\n")));
              pemContent.add("-----END CERTIFICATE-----");

              Path pemOut = certificatesDirectory.resolve(sha1 + ".pem");
              Files.write(pemOut, pemContent);

              continue LOOP;
            }
          }
        }
      }
    }
    catch (Exception ex)
    {
      ex.printStackTrace();
    }
    finally
    {
      context.ungetService(contentFactoryRef);
    }
  }

  @Override
  public void stop()
  {
  }

  private String[] getTrains()
  {
    return new String[] { "juno", "kepler", "luna", "mars", "neon", "oxygen", "photon", "2018-09", "2018-12", "2019-03", "2019-06", "2019-09", "2019-12",
        "2020-03", "2020-06", "2020-09", "2020-12", "2021-03", "2021-06", "2021-09", "2021-12", "2022-03", "2022-06", "2022-09", "2022-12", "2023-03",
        "2023-06", "2023-09", "2023-12", "2024-03", "2024-06", "2024-09", "2024-12", "2025-03", "2025-06", "2025-09", "2025-12", "2026-03", "2026-06",
        "2026-09", "2026-12", "2027-03" };
  }

  private String getStagingTrain()
  {
    String[] trains = getTrains();
    return trains[fakeNextRelease ? trains.length - 2 : trains.length - 1];
  }

  private String getCorrespondingTrain(String train)
  {
    return "staging".equals(train) ? getStagingTrain() : train;
  }

  private URI getEclipsePlatformSite(String train)
  {
    String[] trains = getTrains();
    for (int i = 0; i < trains.length; ++i)
    {
      if (trains[i].equals(train))
      {
        if (train.equals(stagingTrain) && stagingEclipePlatformLocation != null)
        {
          return stagingEclipePlatformLocation;
        }

        String versionSegment = "4." + (i + 2);
        if (i + 1 == trains.length && !isLatestReleased())
        {
          versionSegment += "-I-builds";
        }

        return ECLIPSE_PROJECT_URI.appendSegment(versionSegment);
      }
    }

    throw new RuntimeException("Invalid train: " + train);
  }

  private int compareTrains(String train1, String train2)
  {
    String[] trains = getTrains();
    int train1Index = -1;
    int train2Index = -1;
    for (int i = 0; i < trains.length; ++i)
    {
      String train = trains[i];
      if (train1.equals(train))
      {
        train1Index = i;
      }
      if (train2.equals(train))
      {
        train2Index = i;
      }
    }

    return train1Index - train2Index;
  }

  private String getMostRecentTrain()
  {
    String[] trains = getTrains();
    return trains[trains.length - 1];
  }

  private String getMostRecentReleasedTrain()
  {
    String[] trains = getTrains();
    return trains[trains.length - (isLatestReleased() ? 1 : 2)];
  }

  private String getMostRecentRealTrain()
  {
    String[] trains = getTrains();
    return trains[fakeNextRelease ? trains.length - 2 : trains.length - 1];
  }

  private String[] getRootIUs()
  {
    return new String[] { "org.eclipse.platform.feature.group", "org.eclipse.rcp.feature.group", "org.eclipse.jdt.feature.group",
        "org.eclipse.pde.feature.group" };
  }

  private boolean isLatestReleased()
  {
    return latestReleased;
  }

  public void generate()
  {
    if (updateCertificates)
    {
      updateCertificates();
    }

    getPackageBrandingSites();

    try
    {
      ProductCatalog productCatalog = SetupFactory.eINSTANCE.createProductCatalog();
      productCatalog.setName("org.eclipse.products");
      productCatalog.setLabel("Eclipse.org");
      productCatalog.setDescription("The catalog of products available as <a href='https://www.eclipse.org/downloads/'>packaged downloads</a> at Eclipse.org.");

      EMap<String, String> brandingInfos = getBrandingInfos(productCatalog);
      brandingInfos.put(AnnotationConstants.KEY_README_PATH, "readme/readme_eclipse.html");
      brandingInfos.put(AnnotationConstants.KEY_APP_NAME, "Eclipse");

      Annotation statsSending = BaseFactory.eINSTANCE.createAnnotation(AnnotationConstants.ANNOTATION_STATS_SENDING);
      statsSending.getDetails().put(AnnotationConstants.KEY_URI, SetupCoreUtil.STATS_URI);
      productCatalog.getAnnotations().add(statsSending);

      InstallationTask installationTask = SetupFactory.eINSTANCE.createInstallationTask();
      installationTask.setID("installation");
      productCatalog.getSetupTasks().add(installationTask);

      productCatalog.getSetupTasks().addAll(createOomphP2Task(null));

      emfRepositoryLocation = trimEmptyTrailingSegment(URI.createURI(
          loadLatestRepository(manager, URI.createURI("https://download.eclipse.org/modeling/emf/emf/builds/release/latest"), true).getLocation().toString()))
              .toString();

      RepositoryLoader repositoryLoader = new RepositoryLoader(this);
      repositoryLoader.perform("staging");
      repositoryLoader.perform(TRAINS);

      System.out.println("#################################################################################################################");
      System.out.println();

      List<String> ids = new ArrayList<>(trainsAndVersions.keySet());
      Collections.sort(ids, new Comparator<String>()
      {
        @Override
        public int compare(String id1, String id2)
        {
          int result = getLatestTrain(id2) - getLatestTrain(id1);
          if (result == 0)
          {
            String label1 = StringUtil.safe(labels.get(id1));
            String label2 = StringUtil.safe(labels.get(id2));
            result = label1.compareTo(label2);
          }

          return result;
        }

        private int getLatestTrain(String id)
        {
          List<TrainAndVersion> list = trainsAndVersions.get(id);
          TrainAndVersion lastEntry = list.get(list.size() - 1);
          String lastTrain = lastEntry.getTrain();

          for (int i = 0; i < TRAINS.length; i++)
          {
            String train = TRAINS[i];
            if (train == lastTrain)
            {
              return i;
            }
          }

          throw new IllegalStateException();
        }
      });

      for (String id : ids)
      {
        products.put(id, null);
      }

      new ProductGenerator(this).perform(ids);

      final EList<Product> products = productCatalog.getProducts();
      products.addAll(this.products.values());
      final List<String> productIDs = new UniqueEList<>(PRODUCT_IDS);
      for (Product product : products)
      {
        productIDs.add(product.getName());
      }

      ECollections.sort(products, new Comparator<Product>()
      {
        @Override
        public int compare(Product product1, Product product2)
        {
          int index1 = productIDs.indexOf(product1.getName());
          int index2 = productIDs.indexOf(product2.getName());
          return index1 - index2;
        }
      });

      System.out.println("#################################################################################################################");
      System.out.println();

      if (IS_RANGE_NARROW)
      {
        checkVersionRanges(productCatalog);
      }
      // addIntegrationVersions(productCatalog);
      postProcess(productCatalog);

      if (brandingNotification)
      {
        addBrandingNotificationAnnotations(productCatalog);
      }

      BaseResourceFactoryImpl baseResourceFactoryImpl = new BaseResourceFactoryImpl();
      Resource resource = baseResourceFactoryImpl.createResource(outputLocation == null ? URI.createURI("org.eclipse.products.setup") : outputLocation);
      resource.getContents().add(productCatalog);

      if (outputLocation != null)
      {
        URI jresURI = outputLocation.trimSegments(1).appendSegment("org.eclipse.jres.setup");
        Resource jresResource = baseResourceFactoryImpl.createResource(jresURI);
        Macro jreMacro = getJREs();
        jresResource.getContents().add(jreMacro);
        jresResource.save(Collections.singletonMap(Resource.OPTION_SAVE_ONLY_IF_CHANGED, Resource.OPTION_SAVE_ONLY_IF_CHANGED_MEMORY_BUFFER));

        for (Product product : new ArrayList<>(products))
        {
          if (ALL_PRODUCT_ID.equals(product.getName()))
          {
            products.remove(product);

            URI allProductURI = outputLocation.trimSegments(1).appendSegment("org.eclipse.all.product.setup");
            Resource allProductResource = baseResourceFactoryImpl.createResource(allProductURI);
            EclipseIniTask eclipseIniTask = SetupFactory.eINSTANCE.createEclipseIniTask();
            eclipseIniTask.setVm(true);
            eclipseIniTask.setOption("-Xmx");
            eclipseIniTask.setValue("5g");
            product.getSetupTasks().add(eclipseIniTask);
            allProductResource.getContents().add(product);

            allProductResource.save(Collections.singletonMap(Resource.OPTION_SAVE_ONLY_IF_CHANGED, Resource.OPTION_SAVE_ONLY_IF_CHANGED_MEMORY_BUFFER));
          }

          if (ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(product.getName()))
          {
            products.remove(product);

            URI eclipsePlatformSDKProductURI = outputLocation.trimSegments(1).appendSegment("org.eclipse.platform.sdk.product.setup");
            Resource eclipsePlatformSDKProductResource = baseResourceFactoryImpl.createResource(eclipsePlatformSDKProductURI);
            EclipseIniTask eclipseIniTask = SetupFactory.eINSTANCE.createEclipseIniTask();
            eclipseIniTask.setVm(true);
            eclipseIniTask.setOption("-Xmx");
            eclipseIniTask.setValue("3g");
            product.getSetupTasks().add(eclipseIniTask);

            eclipsePlatformSDKProductResource.getContents().add(product);

            eclipsePlatformSDKProductResource
                .save(Collections.singletonMap(Resource.OPTION_SAVE_ONLY_IF_CHANGED, Resource.OPTION_SAVE_ONLY_IF_CHANGED_MEMORY_BUFFER));
          }
        }

        resource.save(Collections.singletonMap(Resource.OPTION_SAVE_ONLY_IF_CHANGED, Resource.OPTION_SAVE_ONLY_IF_CHANGED_MEMORY_BUFFER));

        savePGPKeys();
      }
    }
    catch (Exception ex)
    {
      ex.printStackTrace();
    }
  }

  private void computePatches() throws Exception
  {
    for (Map.Entry<String, Set<IInstallableUnit>> entry : patches.entrySet())
    {
      URI uri = URI.createURI(entry.getKey());
      IMetadataRepository latestRepository = loadLatestRepository(manager, uri, true);
      for (IInstallableUnit iu : latestRepository
          .query(QueryUtil.createCompoundQuery(List.of(QueryUtil.createLatestIUQuery(), QueryUtil.createIUPatchQuery()), true), null))
      {
        entry.getValue().add(iu);
      }
    }
  }

  private void savePGPKeys() throws IOException
  {
    try
    {
      getPGPKeys(new java.net.URI("https://download.eclipse.org/staging/" + getMostRecentRealTrain()));
      // This has keys that currently are not on the train.
      getPGPKeys(new java.net.URI("https://download.eclipse.org/wildwebdeveloper/releases/latest"));
    }
    catch (Exception ex)
    {
      ex.printStackTrace();
    }

    for (PGPPublicKey key : new ArrayList<>(pgpKeys.values()))
    {
      pgpKeys.putAll(keyService.getVerifiedCertifications(key).stream().collect(Collectors.toMap(PGPPublicKeyService::toHexFingerprint, Function.identity())));
    }

    for (Entry<String, PGPPublicKey> entry : new LinkedHashSet<>(pgpKeys.entrySet()))
    {
      String fingerprint = entry.getKey();

      List<String> ids = new ArrayList<>();
      for (Iterator<String> userIDs = entry.getValue().getUserIDs(); userIDs.hasNext();)
      {
        String userID = userIDs.next();
        ids.add(userID);
      }

      System.out.println(fingerprint + " -> " + String.join(",", ids));

      String url = "https://keyserver.ubuntu.com/pks/lookup?search=0x" + fingerprint + "&fingerprint=on&options=mr&op=index";
      String pub = null;
      for (String line : IOUtil.readLines(uriConverter.createInputStream(URI.createURI(url)), "UTF-8"))
      {
        System.out.print("  ");
        System.out.println(line);
        Matcher matcher = PUB.matcher(line);
        if (matcher.matches())
        {
          pub = matcher.group(1).toLowerCase();
        }
      }

      if (!pub.equals(fingerprint))
      {
        // pgpKeys.remove(fingerprint);
        System.out.println("  **removing this subkey**");
      }

      System.out.println();
    }

    URI trustedKeys = outputLocation.trimSegments(1).appendSegment("keys").appendSegment("trusted-keys.asc");
    try (ArmoredOutputStream out = ArmoredOutputStream.builder().setVersion(null).build(uriConverter.createOutputStream(trustedKeys)))
    {
      for (PGPPublicKey key : pgpKeys.values())
      {
        key.encode(out);
      }
    }
  }

  private void getPGPKeys(java.net.URI uri) throws ProvisionException
  {
    IArtifactRepository repository = artifactManager.loadRepository(uri, null);
    for (IArtifactKey key : repository.query(ArtifactKeyQuery.ALL_KEYS, null))
    {
      for (IArtifactDescriptor descriptor : repository.getArtifactDescriptors(key))
      {
        PGPPublicKeyStore keys = PGPSignatureVerifier.getKeys(descriptor);
        for (PGPPublicKey pgpKey : keys.all())
        {
          String fingerPrint = PGPPublicKeyService.toHexFingerprint(pgpKey);
          synchronized (pgpKeys)
          {
            pgpKeys.computeIfAbsent(fingerPrint, it -> keyService.addKey(pgpKey));
          }
        }
      }
    }
  }

  private List<SetupTask> createOomphP2Task(String emfRepository)
  {
    List<SetupTask> result = new ArrayList<>();
    Requirement oomphRequirement = P2Factory.eINSTANCE.createRequirement("org.eclipse.oomph.setup.feature.group");
    Repository oomphRepository = P2Factory.eINSTANCE.createRepository("${" + SetupProperties.PROP_UPDATE_URL + "}");

    P2Task p2Task = SetupP2Factory.eINSTANCE.createP2Task();
    p2Task.getRequirements().add(oomphRequirement);
    p2Task.getRepositories().add(oomphRepository);
    result.add(p2Task);

    if (emfRepository != null)
    {
      VariableTask emfVariable = SetupFactory.eINSTANCE.createVariableTask();
      emfVariable.setName("oomph.emf.update.url");
      emfVariable.setValue(emfRepository);
      emfVariable.setLabel("Oomph's EMF Repository Location");
      emfVariable.setDescription("The location of the EMF repository for satisifying Oomph's dependencies on EMF");
      result.add(emfVariable);

      p2Task.getRepositories().add(P2Factory.eINSTANCE.createRepository("${oomph.emf.update.url}"));
    }

    return result;
  }

  private void generateProduct(String id)
  {
    String label = labels.get(id);
    String p2TaskLabel = stripIncubating(label);

    List<TrainAndVersion> list = trainsAndVersions.get(id);
    int size = list.size();

    TrainAndVersion latestTrainAndVersion = list.get(size - 1);
    String latestTrain = latestTrainAndVersion.getTrain();
    String latestTrainLabel = getTrainLabel(latestTrain);
    Version latestVersion = latestTrainAndVersion.getVersion();
    Map<String, Set<IInstallableUnit>> latestTrainsIUs = latestTrainAndVersion.getIUs();

    boolean discontinued = latestTrain != getMostRecentTrain() && latestTrain != getMostRecentReleasedTrain();
    boolean latestUnreleased = latestTrain == getMostRecentTrain() && !isLatestReleased();

    StringBuilder log = new StringBuilder();
    log.append(label).append(" (").append(id).append(')').append('\n');

    Product product = SetupFactory.eINSTANCE.createProduct();
    product.setName(id);
    setProductLabel(product, label);
    attachBrandingInfos(log, product, discontinued);
    products.put(id, product);

    if (ALL_PRODUCT_ID.equals(id) || ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(id))
    {
      product.getSetupTasks().addAll(createOomphP2Task(ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(id) ? emfRepositoryLocation : null));
    }

    String eclipseVersionPrefix = "";
    if (ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(id))
    {
      Version version = latestTrainAndVersion.getIUs().values().iterator().next().iterator().next().getVersion();
      eclipseVersionPrefix = version.getSegment(0) + "." + version.getSegment(1) + " - ";
    }

    Map<String, Set<IInstallableUnit>> applicablePatches = ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(id)
        ? getApplicablePatches(latestTrainAndVersion.getTrainURI())
        : Map.of();
    addProductVersion(log, product, latestVersion, VersionSegment.MAJOR, latestTrainAndVersion.getTrainURI(), latestTrainAndVersion.getEPPURI(), latestTrain,
        "latest", "Latest (" + eclipseVersionPrefix + latestTrainLabel + ")", p2TaskLabel + " (" + eclipseVersionPrefix + latestTrainLabel + ")",
        latestTrainsIUs, emfRepositoryLocation, applicablePatches);

    if (!latestUnreleased || size != 1)
    {
      int offset = 1;
      if (latestUnreleased && size > 1)
      {
        ++offset;
      }

      TrainAndVersion releasedTrainAndVersion = list.get(size - offset);
      String releasedTrain = releasedTrainAndVersion.getTrain();
      String releasedTrainLabel = getTrainLabel(releasedTrain);
      Version releasedVersion = releasedTrainAndVersion.getVersion();

      if (ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(id))
      {
        Version version = releasedTrainAndVersion.getIUs().values().iterator().next().iterator().next().getVersion();
        eclipseVersionPrefix = version.getSegment(0) + "." + version.getSegment(1) + " - ";
      }

      addProductVersion(log, product, releasedVersion, IS_RANGE_NARROW ? VersionSegment.MINOR : VersionSegment.MAJOR, releasedTrainAndVersion.getTrainURI(),
          releasedTrainAndVersion.getEPPURI(), releasedTrain, "latest.released", "Latest Release (" + eclipseVersionPrefix + releasedTrainLabel + ")",
          p2TaskLabel + " (" + eclipseVersionPrefix + releasedTrainLabel + ")", releasedTrainAndVersion.getIUs(), emfRepositoryLocation);
    }

    for (int i = 0; i < size; i++)
    {
      TrainAndVersion entry = list.get(size - i - 1);
      String train = entry.getTrain();
      String trainLabel = getTrainLabel(train);
      Version version = entry.getVersion();

      String name = train;
      if (ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(id))
      {
        Version eclipseVersion = entry.getIUs().values().iterator().next().iterator().next().getVersion();
        name = eclipseVersion.getSegment(0) + "." + eclipseVersion.getSegment(1);
        trainLabel = name + " - " + trainLabel;
      }

      addProductVersion(log, product, version, IS_RANGE_NARROW ? VersionSegment.MINOR : VersionSegment.MAJOR, entry.getTrainURI(), entry.getEPPURI(), train,
          name, trainLabel, p2TaskLabel + " (" + trainLabel + ")", entry.getIUs(), emfRepositoryLocation);
    }

    System.out.println(log);
  }

  private Map<String, Set<IInstallableUnit>> getApplicablePatches(URI trainURI)
  {
    Map<String, Set<IInstallableUnit>> result = new TreeMap<>();
    try
    {
      IMetadataRepository repository = loadLatestRepository(manager, trainURI, false);
      for (Map.Entry<String, Set<IInstallableUnit>> entry : patches.entrySet())
      {
        IMetadataRepository patchRepository = loadLatestRepository(manager, URI.createURI(entry.getKey()), false);
        for (IInstallableUnit iu : entry.getValue())
        {
          for (IRequirement requirement : iu.getRequirements())
          {
            IQuery<IInstallableUnit> requirementQuery = QueryUtil.createMatchQuery(requirement.getMatches());
            if (patchRepository.query(requirementQuery, null).isEmpty())
            {
              Set<IInstallableUnit> set = repository.query(requirementQuery, null).toSet();
              if (!set.isEmpty())
              {
                result.computeIfAbsent(entry.getKey(), key -> new TreeSet<>()).add(iu);
              }
            }
          }
        }
      }
    }
    catch (Exception ex)
    {
      throw new RuntimeException(ex);
    }

    return result;
  }

  private void generate(final String train) throws ProvisionException, URISyntaxException
  {
    StringBuilder log = new StringBuilder();

    URI originalEPPURI = URI.createURI("staging".equals(train) ? HTTPS_PACKAGES_STAGING : HTTPS_PACKAGES + "/" + train);
    URI eppURI = uriConverter.normalize(originalEPPURI);
    log.append(eppURI);
    boolean isStaging = train.equals(stagingTrain);
    boolean isFake = fakeNextRelease && train.equals(getMostRecentTrain());
    URI eppReplacementURI = null;
    if (isStaging)
    {
      log.append(" -> ").append(stagingEPPLocation);
    }
    else if (isFake)
    {
      eppReplacementURI = URI.createURI(HTTPS_PACKAGES + "/" + getMostRecentRealTrain());
      log.append(" -> ").append(eppReplacementURI);
    }

    URI effectiveEPPURI = isStaging ? stagingEPPLocation : isFake ? eppReplacementURI : eppURI;
    IMetadataRepository eppMetaDataRepository = manager.loadRepository(new java.net.URI(effectiveEPPURI.toString()), null);
    getPGPKeys(eppMetaDataRepository.getLocation());
    IMetadataRepository latestEPPMetaDataRepository = isStaging && stagingUseComposite || compositeTrains.contains(train) || isFake ? eppMetaDataRepository
        : getLatestRepository(manager, eppMetaDataRepository);
    if (latestEPPMetaDataRepository != eppMetaDataRepository)
    {
      URI latestLocation = URI.createURI(latestEPPMetaDataRepository.getLocation().toString());
      log.append(" -> ").append(latestLocation);
      URI relativeLocation = URI.createURI(latestLocation.toString()).deresolve(URI.createURI(effectiveEPPURI.toString()).appendSegment(""));
      if (relativeLocation.isRelative())
      {
        URI actualLatestEPPURI = URI.createURI(URI.createURI(eppURI.toString()).appendSegments(relativeLocation.segments()).toString());
        try
        {
          manager.loadRepository(new java.net.URI(actualLatestEPPURI.toString()), null);
          log.append(" -> ").append(actualLatestEPPURI);
          eppURI = trimEmptyTrailingSegment(actualLatestEPPURI);
        }
        catch (Throwable throwable)
        {
          // Ignore;
        }
      }
    }
    else if (isStaging && stagingEPPLocationIsActual)
    {
      eppURI = stagingEPPLocation;
      log.append(" -> ").append(stagingEPPLocation);
    }

    log.append('\n');

    synchronized (eppMetaDataRepositories)
    {
      eppMetaDataRepositories.put(train, eppMetaDataRepository);
    }

    Map<String, IInstallableUnit> ius = new HashMap<>();

    URI releaseURI = URI.createURI("staging".equals(train) ? STAGING + getStagingTrain() : RELEASES + "/" + train);
    log.append(releaseURI);

    URI effectiveReleaseURI = isFake ? URI.createURI(RELEASES + "/" + getMostRecentRealTrain()) : releaseURI;

    IMetadataRepository releaseMetaDataRepository = loadLatestRepository(manager, isStaging ? stagingTrainLocation : effectiveReleaseURI,
        !(compositeTrains.contains(train) || isStaging && stagingUseComposite));
    if (!isFake)
    {
      if (compositeTrains.contains(train) || isStaging && stagingUseComposite)
      {
        URI latestURI = trimEmptyTrailingSegment(URI.createURI(releaseMetaDataRepository.getLocation().toString()));
        if (!latestURI.equals(releaseURI))
        {
          releaseURI = latestURI.trimSegments(1);
        }
      }
      else
      {
        releaseURI = trimEmptyTrailingSegment(URI.createURI(releaseMetaDataRepository.getLocation().toString()));
      }
    }

    log.append(" -> ").append(releaseURI).append('\n');

    if (!"staging".equals(train))
    {
      log.append(generateEclipsePlatformProduct(train));
    }

    generateFullTrainProduct(train, releaseMetaDataRepository, releaseURI);

    String mostRecentTrain = getMostRecentTrain();
    Set<String> requirements = new HashSet<>();

    for (IInstallableUnit iu : P2Util.asIterable(eppMetaDataRepository.query(QueryUtil.createLatestIUQuery(), null)))
    {
      String fragment = iu.getProperty("org.eclipse.equinox.p2.type.fragment");
      if ("true".equals(fragment))
      {
        continue;
      }

      String label = iu.getProperty("org.eclipse.equinox.p2.name", null);
      if (label == null || label.startsWith("%") || label.equals("Uncategorized"))
      {
        // Ensure that this is removed later,
        // but that the requirements are still processed for filtering roots.
        requirements.add(iu.getId());
      }
      String id = iu.getId();
      if ("epp.package.standard".equals(id))
      {
        label = "Eclipse Standard";
      }

      IInstallableUnit existingIU = ius.get(id);
      if (existingIU == null)
      {
        ius.put(id, iu);
        synchronized (labels)
        {
          String existingLabel = labels.get(id);
          if (existingLabel == null || train.equals(mostRecentTrain) || existingLabel.contains("PHP") && id.contains(".rust"))
          {
            labels.put(id, label);
          }
        }
      }
    }

    for (IInstallableUnit iu : ius.values())
    {
      for (IRequirement requirement : iu.getRequirements())
      {
        if (requirement instanceof IRequiredCapability)
        {
          IRequiredCapability capability = (IRequiredCapability)requirement;
          IMatchExpression<IInstallableUnit> filter = capability.getFilter();
          if (filter != null)
          {
            String value = RequirementImpl.formatMatchExpression(filter);
            if (isInstallRootFilter(value))
            {
              continue;
            }
          }

          if ("org.eclipse.equinox.p2.iu".equals(capability.getNamespace()))
          {
            requirements.add(capability.getName());
          }
        }
      }
    }

    ius.keySet().removeAll(requirements);
    ius.keySet().remove("org.eclipse.epp.package.common.feature.feature.group");

    for (String specialProductID : SPECIAL_PRODUCT_IDS)
    {
      for (IInstallableUnit iu : P2Util
          .asIterable(releaseMetaDataRepository.query(QueryUtil.createLatestQuery(QueryUtil.createIUQuery(specialProductID)), null)))
      {
        String id = iu.getId();
        String label = iu.getProperty("org.eclipse.equinox.p2.name", null);
        ius.put(id, iu);
        synchronized (labels)
        {
          labels.put(id, label);
        }
      }
    }

    LOOP: for (Map.Entry<String, IInstallableUnit> entry : ius.entrySet())
    {
      String id = entry.getKey();
      if (!PRODUCT_IDS.contains(id) && !ALL_PRODUCT_ID.equals(id) && !ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(id)
          && !ECLIPSE_PLATFORM_SDK_PRODUCT_IDE_ID.equals(id) && !SPECIAL_PRODUCT_IDS.contains(id) && !"epp.package.standard".equals(id))
      {
        continue;
      }

      String label = labels.get(id);
      IInstallableUnit iu = entry.getValue();
      final Version version = iu.getVersion();
      log.append("  ").append(label).append("  --  ").append(id).append(" ").append(version).append('\n');

      Map<String, Set<IInstallableUnit>> versionIUs = new HashMap<>();
      gatherReleaseIUs(versionIUs, iu, releaseMetaDataRepository, eppMetaDataRepository);
      filterRoots(versionIUs);

      synchronized (trainsAndVersions)
      {
        List<TrainAndVersion> list = trainsAndVersions.get(id);
        if (list == null)
        {
          list = new ArrayList<>();
          trainsAndVersions.put(id, list);
        }

        for (int i = 0, size = list.size(); i < size; ++i)
        {
          TrainAndVersion trainAndVersion = list.get(i);
          if (compareTrains(trainAndVersion.train, train) > 0)
          {
            list.add(i, new TrainAndVersion(train, version, releaseURI, eppURI, versionIUs));
            continue LOOP;
          }
        }

        list.add(new TrainAndVersion(train, version, releaseURI, eppURI, versionIUs));
      }
    }

    System.out.println(log.toString());
  }

  private String generateEclipsePlatformProduct(String train) throws ProvisionException, URISyntaxException
  {
    StringBuilder log = new StringBuilder();
    URI eclipsePlatformSite = getEclipsePlatformSite(train);
    log.append(eclipsePlatformSite + " -> ");
    IMetadataRepository repository = loadLatestRepository(manager, eclipsePlatformSite, true);
    log.append(repository.getLocation() + "\n");

    Map<String, Set<IInstallableUnit>> versionIUs = new TreeMap<>();
    @SuppressWarnings("unchecked")
    IQuery<IInstallableUnit> query = QueryUtil.createCompoundQuery((List<IQuery<IInstallableUnit>>)(List<?>)Arrays
        .asList(new IQuery<?>[] { QueryUtil.createIUQuery(ECLIPSE_PLATFORM_SDK_PRODUCT_IDE_ID), QueryUtil.createLatestIUQuery() }), true);
    IInstallableUnit ide = null;
    for (IInstallableUnit iu : P2Util.asIterable(repository.query(query, null)))
    {
      String id = iu.getId();
      CollectionUtil.add(versionIUs, id, iu);

      ide = iu;
    }

    if (ide != null)
    {
      synchronized (labels)
      {
        labels.put(ECLIPSE_PLATFORM_SDK_PRODUCT_ID, "Eclipse SDK");
      }

      synchronized (platformMetaDataRepositories)
      {
        platformMetaDataRepositories.put(train, repository);
      }

      URI releaseURI = eclipsePlatformSite.toString().contains("I-builds") ? eclipsePlatformSite : URI.createURI(repository.getLocation().toString());
      synchronized (trainsAndVersions)
      {
        List<TrainAndVersion> list = trainsAndVersions.get(ECLIPSE_PLATFORM_SDK_PRODUCT_ID);
        if (list == null)
        {
          list = new ArrayList<>();
          trainsAndVersions.put(ECLIPSE_PLATFORM_SDK_PRODUCT_ID, list);
        }

        TrainAndVersion newTrainAndVersion = new TrainAndVersion(train, ide.getVersion(), releaseURI, null, versionIUs);
        boolean added = false;
        for (int i = 0, size = list.size(); i < size; ++i)
        {
          TrainAndVersion trainAndVersion = list.get(i);
          if (compareTrains(trainAndVersion.train, train) > 0)
          {
            list.add(i, newTrainAndVersion);
            added = true;
            break;
          }
        }

        if (!added)
        {
          list.add(newTrainAndVersion);
        }
      }
    }

    return log.toString();
  }

  private void generateFullTrainProduct(String train, IMetadataRepository releaseMetaDataRepository, URI releaseURI)
  {
    Map<String, IInstallableUnit> ius = new HashMap<>();

    Set<IInstallableUnit> categories = new HashSet<>();
    Set<String> categorizedIUs = new HashSet<>();
    for (IInstallableUnit iu : P2Util.asIterable(releaseMetaDataRepository.query(QueryUtil.createLatestIUQuery(), null)))
    {
      String id = iu.getId();
      IInstallableUnit existingIU = ius.get(id);
      if (existingIU == null)
      {
        ius.put(id, iu);
      }

      boolean isIncludedCategory = "true".equalsIgnoreCase(iu.getProperty(QueryUtil.PROP_TYPE_CATEGORY)) && !"EclipseRT Target Platform Components".equals(id);
      if (isIncludedCategory)
      {
        categories.add(iu);
        categorizedIUs.add(id);
      }
    }

    categorizedIUs.addAll(SPECIAL_PRODUCT_IDS);
    ius.keySet().retainAll(categorizedIUs);

    Map<String, Set<IInstallableUnit>> versionIUs = new TreeMap<>();
    for (IInstallableUnit iu : ius.values())
    {
      String id = iu.getId();
      CollectionUtil.add(versionIUs, id, iu);
    }

    synchronized (labels)
    {
      labels.put(ALL_PRODUCT_ID, "Eclipse Eierlegende Wollmilchsau");
    }

    synchronized (trainsAndVersions)
    {
      List<TrainAndVersion> list = trainsAndVersions.get(ALL_PRODUCT_ID);
      if (list == null)
      {
        list = new ArrayList<>();
        trainsAndVersions.put(ALL_PRODUCT_ID, list);
      }

      for (String specialProductID : SPECIAL_PRODUCT_IDS)
      {
        IInstallableUnit ide = ius.get(specialProductID);
        boolean added = false;
        for (int i = 0, size = list.size(); i < size; ++i)
        {
          TrainAndVersion trainAndVersion = list.get(i);
          if (compareTrains(trainAndVersion.train, train) > 0)
          {
            list.add(i, new TrainAndVersion(train, ide.getVersion(), releaseURI, null, versionIUs));
            added = true;
            break;
          }
        }

        if (!added)
        {
          list.add(new TrainAndVersion(train, ide.getVersion(), releaseURI, null, versionIUs));
        }
      }
    }
  }

  private URI trimEmptyTrailingSegment(URI uri) throws URISyntaxException
  {
    if (uri.hasTrailingPathSeparator())
    {
      return uri.trimSegments(1);
    }
    return uri;
  }

  private Agent getAgent()
  {
    if (agent == null)
    {
      try
      {
        File agentLocation = File.createTempFile("test-", "-agent");
        agentLocation.delete();
        agentLocation.mkdirs();

        agent = new AgentImpl(null, agentLocation);
      }
      catch (IOException ex)
      {
        throw new IORuntimeException(ex);
      }
    }
    return agent;
  }

  private PGPPublicKeyService getKeyService()
  {
    DefaultPGPPublicKeyService service = (DefaultPGPPublicKeyService)getAgent().getProvisioningAgent().getService(PGPPublicKeyService.class);
    service.setKeyServers(Set.of("keyserver.ubuntu.com"));
    return service;
  }

  private IMetadataRepositoryManager getMetadataRepositoryManager()
  {
    return getAgent().getMetadataRepositoryManager();
  }

  private IArtifactRepositoryManager getArtifactRepositoryManager()
  {
    return getAgent().getArtifactRepositoryManager();
  }

  private IMetadataRepository getLatestRepository(IMetadataRepositoryManager manager, IMetadataRepository repository)
      throws URISyntaxException, ProvisionException
  {
    IMetadataRepository result = repository;
    if (repository instanceof ICompositeRepository<?>)
    {
      ICompositeRepository<?> compositeRepository = (ICompositeRepository<?>)repository;
      long latest = Integer.MIN_VALUE;
      for (java.net.URI childURI : compositeRepository.getChildren())
      {
        childURI = new java.net.URI(trimEmptyTrailingSegment(URI.createURI(childURI.toString().replace("http:", "https:"))).toString());
        IMetadataRepository childRepository = manager.loadRepository(childURI, null);
        String value = childRepository.getProperties().get(IRepository.PROP_TIMESTAMP);
        long timestamp = Long.parseLong(value);
        if (timestamp > latest && !childURI.toString().endsWith("categories"))
        {
          result = childRepository;
          latest = timestamp;
        }
      }
    }

    return result;
  }

  private IMetadataRepository loadLatestRepository(IMetadataRepositoryManager manager, URI releaseURI, boolean loadLatestChild)
      throws URISyntaxException, ProvisionException
  {
    IMetadataRepository releaseMetaDataRepository = manager.loadRepository(new java.net.URI(uriConverter.normalize(releaseURI).toString()), null);
    getPGPKeys(releaseMetaDataRepository.getLocation());
    IMetadataRepository result = releaseMetaDataRepository;
    if (loadLatestChild && releaseMetaDataRepository instanceof ICompositeRepository<?>)
    {
      ICompositeRepository<?> compositeRepository = (ICompositeRepository<?>)releaseMetaDataRepository;
      long latest = Integer.MIN_VALUE;
      for (java.net.URI childURI : compositeRepository.getChildren())
      {
        String trimmedChildURI = trimEmptyTrailingSegment(URI.createURI(childURI.toString().replace("http:", "https:"))).toString();
        if (!trimmedChildURI.startsWith(HTTPS_PACKAGES))
        {
          childURI = new java.net.URI(trimmedChildURI);
          IMetadataRepository childRepository = manager.loadRepository(childURI, null);
          String value = childRepository.getProperties().get(IRepository.PROP_TIMESTAMP);
          long timestamp = Long.parseLong(value);
          if (timestamp > latest)
          {
            result = childRepository;
            latest = timestamp;
          }
        }
      }
    }

    return result;
  }

  @SuppressWarnings("unused")
  private void addIntegrationVersions(ProductCatalog productCatalog)
  {
    List<String> trains = Arrays.asList(getTrains());
    int platformVersion = trains.indexOf(getMostRecentTrain()) - trains.indexOf("neon") + 6;
    for (Product product : productCatalog.getProducts())
    {
      if (SPECIAL_PRODUCT_IDS.contains(product.getName()))
      {
        EList<ProductVersion> versions = product.getVersions();
        ProductVersion version = versions.get(0);
        ProductVersion integrationVersion = EcoreUtil.copy(version);
        integrationVersion.setName("integration");
        integrationVersion.setLabel(version.getLabel().replace("Latest", "Integration"));
        P2Task p2Task = (P2Task)integrationVersion.getSetupTasks().get(0);
        p2Task.getRepositories().add(P2Factory.eINSTANCE.createRepository("https://download.eclipse.org/eclipse/updates/4." + platformVersion + "-I-builds"));
        versions.add(0, integrationVersion);
      }
    }
  }

  private void checkVersionRanges(ProductCatalog productCatalog)
  {
    if (!isLatestReleased())
    {
      for (Product product : productCatalog.getProducts())
      {
        EList<ProductVersion> versions = product.getVersions();
        if (versions.size() > 3)
        {
          ProductVersion latestReleaseVersion = versions.get(1);
          ProductVersion latestDevelopmentVersion = versions.get(2);

          if (getMostRecentTrain().equals(latestDevelopmentVersion.getName()))
          {
            P2Task latestReleaseP2Task = (P2Task)latestReleaseVersion.getSetupTasks().get(0);
            P2Task latestDevelopmentP2Task = (P2Task)latestDevelopmentVersion.getSetupTasks().get(0);

            for (Requirement developmentRequirement : latestDevelopmentP2Task.getRequirements())
            {
              String name = developmentRequirement.getName();
              for (Requirement releaseRequirement : latestReleaseP2Task.getRequirements())
              {
                if (name.equals(releaseRequirement.getName()))
                {
                  VersionRange developmentVersionRange = developmentRequirement.getVersionRange();
                  VersionRange releaseVersionRange = releaseRequirement.getVersionRange();
                  if (developmentVersionRange.equals(releaseVersionRange))
                  {
                    Version minimumVersion = developmentVersionRange.getMinimum();
                    Version maximumVersion = developmentVersionRange.getMaximum();
                    if (minimumVersion instanceof OSGiVersion && maximumVersion instanceof OSGiVersion)
                    {
                      OSGiVersion minimum = (OSGiVersion)minimumVersion;
                      OSGiVersion maximum = (OSGiVersion)maximumVersion;
                      int major = minimum.getMajor();
                      if (major == maximum.getMajor())
                      {
                        developmentRequirement.setVersionRange(new VersionRange(minimum, true, Version.createOSGi(major, maximum.getMinor() + 1, 0), false));
                      }
                    }
                  }

                  break;
                }
              }
            }
          }
        }
      }
    }
  }

  private void postProcess(ProductCatalog productCatalog)
  {
    for (Iterator<Product> it = productCatalog.getProducts().iterator(); it.hasNext();)
    {
      Product product = it.next();
      String id = product.getName();

      if (EXCLUDED_IDS.contains(id))
      {
        it.remove();
      }

      if ("epp.package.standard".equals(id))
      {
        for (ProductVersion version : product.getVersions())
        {
          if (version.getLabel().contains("Mars"))
          {
            P2Task task = (P2Task)version.getSetupTasks().get(0);
            Requirement requirement = task.getRequirements().get(0);
            requirement.setName("epp.package.committers");
          }
        }
      }

      EList<ProductVersion> versions = product.getVersions();
      int last = versions.size() - 1;
      if ("staging".equals(versions.get(last).getName()))
      {
        versions.move(0, last);
      }
    }
  }

  private void addBrandingNotificationAnnotations(ProductCatalog productCatalog)
  {
    EMap<String, String> productCatalogBrandingInfos = getBrandingInfos(productCatalog);
    productCatalogBrandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_URI, eclipseBrandingNotificationURI.toString());
    productCatalogBrandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_LABEL, "SPONSOR");
    productCatalogBrandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_TOOLTIP, "Sponsor the Eclipse IDE");
    productCatalogBrandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_ANIMATION_STYLE, "REPEAT");
    // productCatalogBrandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_COLOR, "color://rgb/172/5/209");
    // brandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_SCOPE, productCatalog.getLabel());

    for (Product product : productCatalog.getProducts())
    {
      String productName = product.getName();
      boolean foreignCatalog = ALL_PRODUCT_ID.equals(productName) || ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(productName);
      EMap<String, String> productBrandingInfos = getBrandingInfos(product);
      if (foreignCatalog)
      {
        // A copy of the annotations on the catalog because these end up in another catalog.
        productBrandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_URI, eclipseBrandingNotificationURI.toString());
        productBrandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_LABEL, "SPONSOR");
        productBrandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_ANIMATION_STYLE, "REPEAT");
        productBrandingInfos.put(AnnotationConstants.KEY_APP_NAME, "Eclipse");
        // productBrandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_COLOR, "color://rgb/12/184/198");
        // brandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_SCOPE, product.getLabel());
      }

      // productBrandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_COLOR, "color://rgb/12/184/198");
      productBrandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_TOOLTIP, "Sponsor the " + product.getLabel());

      if (Boolean.FALSE)
      {
        for (ProductVersion productVersion : product.getVersions())
        {
          EMap<String, String> productVersionBrandingInfos = getBrandingInfos(productVersion);
          productVersionBrandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_COLOR, "color://rgb/12/184/198");
          productBrandingInfos.put(AnnotationConstants.KEY_NOTIFICATION_SCOPE, product.getLabel() + " - " + productVersion.getLabel());
        }
      }
    }
  }

  private void gatherReleaseIUs(Map<String, Set<IInstallableUnit>> releaseIUs, IInstallableUnit iu, IMetadataRepository releaseMetaDataRepository,
      IMetadataRepository eppMetaDataRepository)
  {
    for (IRequirement requirement : iu.getRequirements())
    {
      if (requirement instanceof IRequiredCapability)
      {
        IRequiredCapability capability = (IRequiredCapability)requirement;
        String capabilityName = capability.getName();
        if (capabilityName.endsWith(Requirement.FEATURE_SUFFIX))
        {
          IMatchExpression<IInstallableUnit> filter = capability.getFilter();
          if (filter != null)
          {
            String value = RequirementImpl.formatMatchExpression(filter);
            if (isInstallRootFilter(value))
            {
              continue;
            }
          }

          @SuppressWarnings("unchecked")
          IQueryable<IInstallableUnit> queriable = new CompoundQueryable<IInstallableUnit>(
              new IQueryable[] { releaseMetaDataRepository, eppMetaDataRepository });
          IQuery<IInstallableUnit> query = QueryUtil.createIUQuery(capabilityName, capability.getRange());
          for (IInstallableUnit requiredIU : P2Util.asIterable(queriable.query(query, null)))
          {
            if (CollectionUtil.add(releaseIUs, capabilityName, requiredIU))
            {
              gatherReleaseIUs(releaseIUs, requiredIU, releaseMetaDataRepository, eppMetaDataRepository);
            }
          }
        }
      }
    }
  }

  private void filterRoots(Map<String, Set<IInstallableUnit>> releaseIUs)
  {
    for (Iterator<Map.Entry<String, Set<IInstallableUnit>>> it = releaseIUs.entrySet().iterator(); it.hasNext();)
    {
      String id = it.next().getKey();
      if (!id.endsWith("feature.group") || id.startsWith("org.eclipse.epp") || id.endsWith("epp.feature.group"))
      {
        it.remove();
      }
    }
  }

  private void addProductVersion(StringBuilder log, Product product, Version version, VersionSegment versionSegment, URI trainURI, URI eppURI, String train,
      String name, String label, String p2TaskLabel, Map<String, Set<IInstallableUnit>> ius, String emfRepositoryLocation)
  {
    addProductVersion(log, product, version, versionSegment, trainURI, eppURI, train, name, label, p2TaskLabel, ius, emfRepositoryLocation, Map.of());
  }

  private void addProductVersion(StringBuilder log, Product product, Version version, VersionSegment versionSegment, URI trainURI, URI eppURI, String train,
      String name, String label, String p2TaskLabel, Map<String, Set<IInstallableUnit>> ius, String emfRepositoryLocation,
      Map<String, Set<IInstallableUnit>> applicablePatches)
  {
    log.append("  ").append(label);

    ProductVersion productVersion = SetupFactory.eINSTANCE.createProductVersion();
    productVersion.setName(name);

    if ("Staging".equals(label))
    {
      label += " (" + getStagingTrain() + ")";
    }

    productVersion.setLabel(label);
    product.getVersions().add(productVersion);

    if (train == getMostRecentReleasedTrain() && !name.contains("latest"))
    {
      BaseUtil.setAnnotation(productVersion, AnnotationConstants.ANNOTATION_BRANDING_INFO, AnnotationConstants.KEY_STATUS,
          AnnotationConstants.VALUE_STATUS_CURRENT);
    }
    else if (train != getMostRecentTrain() && train != getMostRecentReleasedTrain() && !"staging".equals(train)
        && BaseUtil.getAnnotation(product, AnnotationConstants.ANNOTATION_BRANDING_INFO, AnnotationConstants.KEY_STATUS) == null)
    {
      BaseUtil.setAnnotation(productVersion, AnnotationConstants.ANNOTATION_BRANDING_INFO, AnnotationConstants.KEY_STATUS,
          AnnotationConstants.VALUE_STATUS_OUTDATED);
    }

    String productName = product.getName();
    VersionRange versionRange = createVersionRange(version, versionSegment);

    if (ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(productName) && version.compareTo(Version.createOSGi(4, 23, 0)) < 0)
    {
      VariableTask oomphUpdateURLVariable = SetupFactory.eINSTANCE.createVariableTask();
      oomphUpdateURLVariable.setName(SetupProperties.PROP_UPDATE_URL);
      oomphUpdateURLVariable.setValue("https://download.eclipse.org/oomph/updates/release");
      productVersion.getSetupTasks().add(oomphUpdateURLVariable);
    }

    boolean isFake = fakeNextRelease && getMostRecentTrain().equals(trainURI.lastSegment());
    Repository packageRepository = null;
    List<Repository> additionalRepositories = new ArrayList<>();
    if (eppURI != null && !isFake)
    {
      packageRepository = P2Factory.eINSTANCE.createRepository();

      // Check if the product IU is really in the EPP repository we will reference.
      // It might be the case that it's only present in an older child of the composite, in which case, we'll must point at the composites.
      if (!ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(productName) && !ALL_PRODUCT_ID.equals(productName) && !SPECIAL_PRODUCT_IDS.contains(productName)
          && train.equals(stagingTrain))
      {
        boolean is_2025_03 = compareTrains(train, "2025-03") == 0;
        if (is_2025_03)
        {
          // additionalRepositories.add(P2Factory.eINSTANCE.createRepository("https://download.eclipse.org/mpc/drops/1.11.0/v20250125-1342"));
        }

        try
        {
          IMetadataRepository eppMetadataRepository = manager.loadRepository(new java.net.URI(eppURI.toString()), null);
          getPGPKeys(eppMetadataRepository.getLocation());
          if (!eppMetadataRepository.query(QueryUtil.createIUQuery(productName), null).iterator().hasNext())
          {
            eppURI = eppURI.trimSegments(1);
            trainURI = trainURI.trimSegments(1);
            log.append(" {missing}");
          }
        }
        catch (Exception ex)
        {
          throw new RuntimeException(ex);
        }
      }

      // We only have URI mappings for a train that does not yet exist, so redirect it to the current released on.
      URI actualEPPURI = uriConverter.getURIMap().values().contains(eppURI) ? URI.createURI(HTTPS_PACKAGES + "/" + getMostRecentReleasedTrain()) : eppURI;
      packageRepository.setURL(actualEPPURI.toString());
    }

    Repository releaseRepository = P2Factory.eINSTANCE.createRepository();
    releaseRepository.setURL(trainURI.toString());

    if (!ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(productName))
    {
      releaseRepository.getAnnotations().add(BaseFactory.eINSTANCE.createAnnotation(AnnotationConstants.ANNOTATION_RELEASE_TRAIN));
    }

    if (isFake)
    {
      RedirectionTask redirectionTask = SetupFactory.eINSTANCE.createRedirectionTask();
      redirectionTask.setSourceURL(trainURI.toString());
      redirectionTask.setTargetURL(RELEASES + "/" + getMostRecentRealTrain());
      productVersion.getSetupTasks().add(redirectionTask);
    }

    P2Task p2Task = SetupP2Factory.eINSTANCE.createP2Task();
    p2Task.setLabel(p2TaskLabel);

    List<Requirement> obsoleteMylynRequirements = new ArrayList<Requirement>();
    if (!ALL_PRODUCT_ID.equals(productName) && !ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(productName))
    {
      Requirement requirement = P2Factory.eINSTANCE.createRequirement();
      requirement.setName(productName);
      requirement.setVersionRange(versionRange);
      p2Task.getRequirements().add(requirement);
      addRootIURequirements(p2Task.getRequirements(), versionSegment, ius);
      IInstallableUnit productIU = addAdditionalInstallRootIURequirements(p2Task.getRequirements(), productName, train);
      if (productIU != null && "true".equals(productIU.getProperty("org.eclipse.update.install.sources")))
      {
        p2Task.setProfileProperties("org.eclipse.update.install.sources=true");
      }

      for (Requirement additionalRequirement : p2Task.getRequirements())
      {
        String additionalRequirementName = additionalRequirement.getName();
        if ("org.eclipse.passage.ldc.feature.feature.group".equals(additionalRequirementName))
        {
          if (compareTrains(train, "2022-03") < 0)
          {
            additionalRequirement.setVersionRange(new VersionRange(Version.create("2.2.1"), true, Version.MAX_VERSION, true));
            p2Task.getRepositories().add(P2Factory.eINSTANCE.createRepository("https://download.eclipse.org/passage/updates/release/2.2.1"));
            if (compareTrains(train, "2021-12") < 0)
            {
              p2Task.getRepositories()
                  .add(P2Factory.eINSTANCE.createRepository("https://download.eclipse.org/tools/orbit/downloads/drops2/R20211213173813/repository"));
            }
            break;
          }
        }

        boolean is_2023_09 = compareTrains(train, "2023-09") == 0;
        boolean is_2024_03 = compareTrains(train, "2024-03") == 0;
        if (is_2023_09 || is_2024_03)
        {
          if (additionalRequirementName.startsWith("org.eclipse.mylyn") && !additionalRequirementName.contains("mylyn.wiki"))
          {
            if (obsoleteMylynRequirements.isEmpty())
            {
              for (String obsoleteMylynFeature : is_2024_03 ? OBSOELETE_MYLYN_FEATURES2 : OBSOELETE_MYLYN_FEATURES)
              {
                Requirement obsoleteMylynRequirement = P2Factory.eINSTANCE.createRequirement();
                obsoleteMylynRequirement.setName(obsoleteMylynFeature);
                obsoleteMylynRequirement.setMin(0);
                obsoleteMylynRequirement.setMax(0);
                obsoleteMylynRequirements.add(obsoleteMylynRequirement);
              }
            }
          }
        }
      }
    }
    else
    {
      EList<Requirement> requirements = p2Task.getRequirements();
      addAllRootIURequirements(requirements, versionSegment, ius);
      requirements.move(0, requirements.size() - 1);

      if (ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(productName))
      {
        IInstallableUnit ideIU = ius.values().iterator().next().iterator().next();
        if (ideIU.getVersion().compareTo(Version.parseVersion("4.39")) >= 0)
        {
          Set<String> rootInstallIUs = getRootInstallIUs(ideIU);
          for (String id : rootInstallIUs)
          {
            if (!id.endsWith(".source.feature.group"))
            {
              Requirement requirement = P2Factory.eINSTANCE.createRequirement();
              requirement.setName(id);
              requirements.add(requirement);
            }
          }
        }
      }
    }

    p2Task.getRequirements().addAll(obsoleteMylynRequirements);

    if (!SPECIAL_PRODUCT_IDS.contains(productName) && packageRepository != null)
    {
      p2Task.getRepositories().add(packageRepository);
    }

    p2Task.getRepositories().add(releaseRepository);

    p2Task.getRepositories().addAll(additionalRepositories);

    if (compareTrains(train, "luna") < 0)
    {
      Repository emfRepository = P2Factory.eINSTANCE.createRepository(emfRepositoryLocation);
      p2Task.getRepositories().add(emfRepository);
    }

    if (ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(productName))
    {
      for (Repository repository : p2Task.getRepositories())
      {
        if (repository.getURL().contains("I-builds"))
        {
          Repository oomphNightlyBuildRepository = P2Factory.eINSTANCE.createRepository("https://download.eclipse.org/oomph/updates/latest");
          p2Task.getRepositories().add(oomphNightlyBuildRepository);
          break;
        }
      }
    }

    productVersion.getSetupTasks().add(p2Task);

    if (Boolean.FALSE && ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(productName) && compareTrains(train, "2023-12") == 0)
    {
      Repository mpcRepository = P2Factory.eINSTANCE.createRepository("https://download.eclipse.org/mpc/drops/1.10.2/v20231116-1812");
      p2Task.getRepositories().add(mpcRepository);

      if (!ALL_PRODUCT_ID.equals(productName))
      {
        Requirement requirement = P2Factory.eINSTANCE.createRequirement();
        requirement.setName("org.eclipse.ecf.filetransfer.httpclient5.feature.feature.group");
        requirement.setVersionRange(VersionRange.emptyRange);
        p2Task.getRequirements().add(1, requirement);

        EclipseIniTask eclipseIniTask = SetupFactory.eINSTANCE.createEclipseIniTask();
        eclipseIniTask.setVm(true);
        eclipseIniTask.setOption("-Dorg.eclipse.ecf.provider.filetransfer.excludeContributors=");
        eclipseIniTask.setValue("org.eclipse.ecf.provider.filetransfer.httpclientjava");
        productVersion.getSetupTasks().add(eclipseIniTask);
      }
    }

    String idPrefix = "tooling" + (SPECIAL_PRODUCT_IDS.contains(productName) || ALL_PRODUCT_ID.equals(productName) ? "epp.package.java"
        : ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(productName) ? "org.eclipse.platform.ide" : productName) + ".ini.";

    Version maxJavaVersion = null;
    if (train.compareTo("neon") >= 0)
    {
      maxJavaVersion = Version.create("1.8.0");
    }

    IMetadataRepository metadataRepository = ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(productName) ? platformMetaDataRepositories.get(train)
        : eppMetaDataRepositories.get(train);
    {
      Version javaVersion = getRequiredJavaVersion(metadataRepository, idPrefix);
      if (maxJavaVersion == null || javaVersion != null && maxJavaVersion.compareTo(javaVersion) < 0)
      {
        maxJavaVersion = javaVersion;
      }
    }

    if (maxJavaVersion == null && ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(productName))
    {
      idPrefix = "toolingepp.package.java.ini.";
      maxJavaVersion = getRequiredJavaVersion(eppMetaDataRepositories.get(train), idPrefix);
    }

    if (maxJavaVersion != null)
    {
      String javaVersion = maxJavaVersion.toString();
      while (javaVersion.endsWith(".0"))
      {
        javaVersion = javaVersion.substring(0, javaVersion.length() - 2);
      }

      productVersion.setRequiredJavaVersion(javaVersion);
      log.append(" --> Java ").append(javaVersion);
    }

    Map<URI, Map<String, URI>> releases = sites.get(train);
    String productLabel = product.getLabel();
    String key = getKey(productLabel);
    URI siteURI = null;
    if (releases != null)
    {
      for (Map.Entry<URI, Map<String, URI>> productEntry : releases.entrySet())
      {
        Map<String, URI> productLocations = productEntry.getValue();
        siteURI = productLocations.get(key);
        if (siteURI == null)
        {
          if (product.getName().startsWith("epp.") || ALL_PRODUCT_ID.equals(product.getName()))
          {
            siteURI = productEntry.getKey();
          }
          else
          {
            siteURI = URI.createURI("https://download.eclipse.org/eclipse/downloads/");
          }

          log.append(" No version specific branding site -> ").append(siteURI);
        }
      }
    }

    String configurationID = "tooling" + (SPECIAL_PRODUCT_IDS.contains(productName) || ALL_PRODUCT_ID.equals(productName) ? "epp.package.java"
        : ECLIPSE_PLATFORM_SDK_PRODUCT_ID.equals(productName) ? "org.eclipse.platform.ide" : productName) + ".configuration";
    String applicationFilter = getConfigurationFilter(metadataRepository, configurationID);
    p2Task.getRequirements().get(0).setFilter(applicationFilter);

    for (Map.Entry<String, Set<IInstallableUnit>> entry : applicablePatches.entrySet())
    {
      for (IInstallableUnit iu : entry.getValue())
      {
        VariableTask variableTask = SetupFactory.eINSTANCE.createVariableTask();
        variableTask.setType(VariableType.BOOLEAN);
        variableTask.setStorageURI(VariableTask.INSTALLATION_STORAGE_URI);
        String iuName = iu.getProperty("org.eclipse.equinox.p2.name", null);
        String iuDescription = iu.getProperty("org.eclipse.equinox.p2.description", null);

        String shortId = iu.getId().replaceAll("org.eclipse.(.*).feature.group", "$1");
        variableTask.setName("install." + shortId + "." + iu.getVersion().getSegment(1));
        variableTask.setDefaultValue("false");
        variableTask.setLabel("Install " + iuName);
        variableTask.setDescription(iuDescription);
        variableTask.getAnnotations().add(BaseFactory.eINSTANCE.createAnnotation(AnnotationConstants.ANNOTATION_SIMPLE_MODE_DEFAULT_VARIABLE));
        productVersion.getSetupTasks().add(variableTask);

        CompoundTask compoundTask = SetupFactory.eINSTANCE.createCompoundTask();
        compoundTask.setName(iuName);
        compoundTask.setFilter("(" + variableTask.getName() + "=true)");
        productVersion.getSetupTasks().add(compoundTask);

        P2Task patchP2Task = SetupP2Factory.eINSTANCE.createP2Task();
        patchP2Task.setLabel(iuName);
        patchP2Task.getRequirements()
            .add(P2Factory.eINSTANCE.createRequirement(iu.getId(), P2Factory.eINSTANCE.createVersionRange(iu.getVersion(), VersionSegment.MINOR), true, true));
        patchP2Task.getRepositories().add(P2Factory.eINSTANCE.createRepository(entry.getKey()));
        compoundTask.getSetupTasks().add(patchP2Task);
      }
    }

    if (siteURI != null)
    {
      BaseUtil.setAnnotation(productVersion, AnnotationConstants.ANNOTATION_BRANDING_INFO, AnnotationConstants.KEY_SITE_URI, siteURI.toString());
      if (isIncubating(siteURI))
      {
        BaseUtil.setAnnotation(productVersion, AnnotationConstants.ANNOTATION_BRANDING_INFO, AnnotationConstants.KEY_INCUBATING, "true");
      }
    }

    BaseUtil.setAnnotation(productVersion, AnnotationConstants.ANNOTATION_BRANDING_INFO, AnnotationConstants.SHORTCUT,
        product.getLabel().replaceAll(" \\(.+\\)", "").replace("/", " and ") + " - " + label.replaceAll(" \\(.+\\)", ""));

    log.append('\n');
  }

  private String getConfigurationFilter(IMetadataRepository metadataRepository, String configurationID)
  {
    Iterator<IInstallableUnit> configurationIUs = P2Util.asIterable(metadataRepository.query(QueryUtil.createIUQuery(configurationID), null)).iterator();
    if (configurationIUs.hasNext())
    {
      IInstallableUnit configurationIU = configurationIUs.next();
      Set<String> filterValues = new TreeSet<>();
      for (IRequirement requirement : configurationIU.getRequirements())
      {
        IMatchExpression<IInstallableUnit> filter = requirement.getFilter();
        if (filter != null)
        {
          String value = RequirementImpl.formatMatchExpression(filter);
          Matcher matcher = ARCH_OS_WS_FILTER_PATTERN.matcher(value);
          if (matcher.matches())
          {
            filterValues.add(value);
          }
        }
      }

      if (!filterValues.isEmpty())
      {
        StringBuilder compositeFilter = new StringBuilder("(|");
        for (String value : filterValues)
        {
          compositeFilter.append(value);
        }

        String applicationFilter = compositeFilter.append(')').toString();
        return applicationFilter;
      }

      throw new RuntimeException("Configuration " + configurationID + " filters not found in " + metadataRepository.getLocation());
    }

    throw new RuntimeException("Configuration " + configurationID + " not found in " + metadataRepository.getLocation());
  }

  private Version getRequiredJavaVersion(IMetadataRepository metadataRepository, String idPrefix)
  {
    Version maxJavaVersion = null;
    if (metadataRepository != null)
    {
      for (IInstallableUnit iu : P2Util.asIterable(metadataRepository.query(QueryUtil.createIUAnyQuery(), null)))
      {
        String id = iu.getId();
        if (id.startsWith(idPrefix))
        {
          Version javaVersion = getRequiredJavaVersion(iu);
          if (maxJavaVersion == null || javaVersion != null && maxJavaVersion.compareTo(javaVersion) < 0)
          {
            maxJavaVersion = javaVersion;
          }
        }
      }
    }

    return maxJavaVersion;
  }

  private Version getRequiredJavaVersion(IInstallableUnit iu)
  {
    Version maxJavaVersion = null;
    Collection<ITouchpointData> touchpointDatas = iu.getTouchpointData();
    if (touchpointDatas != null)
    {
      for (ITouchpointData touchpointData : touchpointDatas)
      {
        ITouchpointInstruction instruction = touchpointData.getInstruction("configure");
        if (instruction != null)
        {
          String body = instruction.getBody();
          if (body != null)
          {
            int pos = body.indexOf(JAVA_VERSION_PREFIX);
            if (pos != -1)
            {
              pos += JAVA_VERSION_PREFIX.length();
              Version javaVersion = Version.parseVersion(body.substring(pos, body.indexOf(')', pos)));
              if (maxJavaVersion == null || maxJavaVersion.compareTo(javaVersion) < 0)
              {
                maxJavaVersion = javaVersion;
              }
            }
          }
        }
      }
    }

    return maxJavaVersion;
  }

  /**
   * Returns a unique key for each product label.
   * The key's value is arbitrary and not used as anything other than a key into various maps in catalog generator.
   *
   * @param productLabel the user visible label of the product.
   * @return a unique key.
   */
  private String getKey(String productLabel)
  {
    // The order of checks in this method is relevant as some product
    // labels tests may be true for multiple of the ifs below.
    if (productLabel.contains("Eierlegende"))
    {
      return "All";
    }
    else if (productLabel.contains("JavaScript"))
    {
      return "JavaScript";
    }
    else if (productLabel.contains("Enterprise") || productLabel.contains(" EE ") || productLabel.contains("Web"))
    {
      return "EE";
    }
    else if (productLabel.contains("Java Developer"))
    {
      return "Java";
    }
    else if (productLabel.contains("Mobile"))
    {
      return "Mobile";
    }
    else if (productLabel.contains("Embedded"))
    {
      return "EmbedC";
    }
    else if (productLabel.contains("C/C++"))
    {
      return "C";
    }
    else if (productLabel.contains("Scout"))
    {
      return "Scout";
    }
    else if (productLabel.contains("Parallel"))
    {
      return "Parallel";
    }
    else if (productLabel.contains(" Report "))
    {
      return "Report";
    }
    else if (productLabel.contains("Automotive"))
    {
      return "Automotive";
    }
    else if (productLabel.contains("DSL"))
    {
      return "DSL";
    }
    else if (productLabel.contains("Modeling"))
    {
      return "Modeling";
    }
    else if (productLabel.contains("Testers"))
    {
      return "Testers";
    }
    else if (productLabel.contains("RCP"))
    {
      return "RCP";
    }
    else if (productLabel.contains("Standard") || productLabel.contains("Committers"))
    {
      return "Committers";
    }
    else if (productLabel.contains("PHP"))
    {
      return "PHP";
    }
    else if (productLabel.contains("Classic"))
    {
      return "Classic";
    }
    else if (productLabel.contains("SOA"))
    {
      return "SOA";
    }
    else if (productLabel.equals("Eclipse Platform"))
    {
      return "Platform";
    }
    else if (productLabel.equals("Eclipse SDK"))
    {
      return "SDK";
    }
    else if (productLabel.contains("Android"))
    {
      return "Android";
    }
    else if (productLabel.contains("Rust"))
    {
      return "Rust";
    }
    else if (productLabel.contains("Scientific"))
    {
      return "Scientific";
    }

    throw new RuntimeException("No key for " + productLabel);
  }

  private VersionRange createVersionRange(Version version, VersionSegment versionSegment)
  {
    VersionRange versionRange = P2Factory.eINSTANCE.createVersionRange(version, versionSegment);
    if (versionSegment == VersionSegment.MAJOR)
    {
      // When expanding to major, we only want to expand the upper bound to major and the lower bound to minor.
      VersionRange minorVersionRange = P2Factory.eINSTANCE.createVersionRange(version, VersionSegment.MINOR);
      versionRange = new VersionRange(minorVersionRange.getMinimum(), true, versionRange.getMaximum(), false);
    }

    return versionRange;
  }

  private void addRootIURequirements(EList<Requirement> requirements, VersionSegment versionSegment, Map<String, Set<IInstallableUnit>> ius)
  {
    for (String iu : getRootIUs())
    {
      Set<IInstallableUnit> rootIUs = ius.get(iu);
      if (rootIUs != null)
      {
        addRootIURequirements(requirements, versionSegment, iu, rootIUs);
      }
    }
  }

  private void addAllRootIURequirements(EList<Requirement> requirements, VersionSegment versionSegment, Map<String, Set<IInstallableUnit>> ius)
  {
    for (Map.Entry<String, Set<IInstallableUnit>> entry : ius.entrySet())
    {
      addRootIURequirements(requirements, versionSegment, entry.getKey(), entry.getValue());
    }
  }

  private void addRootIURequirements(EList<Requirement> requirements, VersionSegment versionSegment, String id, Set<IInstallableUnit> rootIUs)
  {
    VersionRange range = null;
    for (IInstallableUnit rootIU : rootIUs)
    {
      boolean isCategory = "true".equalsIgnoreCase(rootIU.getProperty(QueryUtil.PROP_TYPE_CATEGORY));
      if (isCategory)
      {
        Requirement requirement = P2Factory.eINSTANCE.createRequirement();
        requirement.setName(id);
        requirement.setVersionRange(VersionRange.emptyRange);
        if (id.equals("Linux Tools"))
        {
          requirement.setFilter("(osgi.os=linux)");
        }

        requirements.add(requirement);
        return;
      }

      Version version = rootIU.getVersion();
      VersionRange versionRange = createVersionRange(version, versionSegment);
      if (range == null)
      {
        range = versionRange;
      }
    }

    if (range != null)
    {
      Requirement requirement = P2Factory.eINSTANCE.createRequirement();
      requirement.setName(id);
      requirement.setVersionRange(range);
      requirements.add(requirement);
    }
  }

  private IInstallableUnit addAdditionalInstallRootIURequirements(EList<Requirement> requirements, String productName, String train)
  {
    IMetadataRepository eppMetadataRepository = eppMetaDataRepositories.get(train);
    IInstallableUnit maxProductIU = null;
    if (eppMetadataRepository != null)
    {
      for (IInstallableUnit productIU : eppMetadataRepository.query(QueryUtil.createIUQuery(productName), null))
      {
        if (maxProductIU == null || productIU.getVersion().compareTo(maxProductIU.getVersion()) > 0)
        {
          maxProductIU = productIU;
        }
      }
    }

    if (maxProductIU != null)
    {
      Set<String> rootInstallIUs = getRootInstallIUs(maxProductIU);
      if (rootInstallIUs != null)
      {
        Set<String> ids = requirements.stream().map(Requirement::getName).collect(Collectors.toSet());
        for (String id : rootInstallIUs)
        {
          if (!ids.contains(id))
          {
            Requirement requirement = P2Factory.eINSTANCE.createRequirement();
            if ("2022-12".equals(train) && "org.eclipse.emf.cdo.epp.feature.group".equals(id))
            {
              id = "org.eclipse.emf.cdo.sdk.feature.group";
            }

            requirement.setName(id);
            requirements.add(requirement);
          }
        }
      }

      if (productName.startsWith("epp.package") && "2022-09".equals(train) && !requirements.stream().anyMatch(r -> {
        String name = r.getName();
        return "org.eclipse.jdt.feature.group".equals(name) || "org.eclipse.sdk.feature.group".equals(name);
      }))
      {
        Requirement requirement = P2Factory.eINSTANCE.createRequirement();
        requirement.setName("org.eclipse.jdt.core");
        requirements.add(requirement);
        requirement.setOptional(true);
      }
    }

    return maxProductIU;
  }

  private String getTrainLabel(String train)
  {
    return Character.toString(Character.toUpperCase(train.charAt(0))) + train.substring(1);
  }

  private void setProductLabel(Product product, String label)
  {
    product.setLabel(stripIncubating(label));
  }

  private String stripIncubating(String label)
  {
    return label.replaceFirst("(?i) \\(includes Incubating components\\)", "");
  }

  private void attachBrandingInfos(final StringBuilder log, final Product product, boolean discontinued)
  {
    String name = product.getName();

    if (discontinued)
    {
      getBrandingInfos(product).put(AnnotationConstants.KEY_STATUS, AnnotationConstants.VALUE_STATUS_DISCONTINUED);
    }

    if (name.equals("org.eclipse.platform.ide"))
    {
      product.setDescription("This package contains the absolute minimal IDE, suitable only as a base for installing other tools.");
      return;
    }

    if (name.equals(ECLIPSE_PLATFORM_SDK_PRODUCT_IDE_ID))
    {
      product.setDescription("This package contains the IDE provided by the Eclipse project's platform build.");
      return;
    }

    if (name.equals(ALL_PRODUCT_ID))
    {
      product.setDescription(
          "This package contains all categorized features of the release train. It can do <a href='https://en.wiktionary.org/wiki/eierlegende_Wollmilchsau'>everything</a>, but it's not pretty.");
      // addImageURI(product, "https://upload.wikimedia.org/wikipedia/commons/a/a7/Wollmilchsau.png");
    }

    if (name.equals(ECLIPSE_PLATFORM_SDK_PRODUCT_ID))
    {
      product.setDescription("This package contains the IDE provided by the Eclipse project's platform build.");
    }

    if (name.startsWith("epp.package."))
    {
      name = name.substring("epp.package.".length());
    }

    final String staticIconURL = ICONS.get(name);
    if (staticIconURL != null)
    {
      addImageURI(product, staticIconURL);
    }

    final String[] trains = getTrains();
    for (int i = trains.length - 1; i >= 0; --i)
    {
      InputStream in = null;

      int trainIndex = i;
      final String branch = stagingTrain != null && i == trains.length - 1 || fakeNextRelease && i == trains.length - 2 ? "master"
          : trains[i].startsWith("20") ? trains[i] + "_R" : trains[i].toUpperCase();

      String url = "https://raw.githubusercontent.com/eclipse-packaging/packages/" + branch + "/packages/org.eclipse.epp.package." + name
          + ".feature/epp.website.xml";
      try
      {
        in = uriConverter.createInputStream(URI.createURI(url));
        log.append(url).append('\n');

        DocumentBuilder documentBuilder = XMLUtil.createDocumentBuilder();
        Element rootElement = XMLUtil.loadRootElement(documentBuilder, in);
        XMLUtil.handleElementsByTagName(rootElement, "packageMetaData", new XMLUtil.ElementHandler()
        {
          @Override
          public void handleElement(Element element) throws Exception
          {
            if (staticIconURL != null)
            {
              log.append(staticIconURL).append('\n');
            }
            else
            {
              String iconurl = element.getAttribute("iconurl");
              if (iconurl != null)
              {
                addImageURI(product, iconurl);
                log.append(iconurl).append('\n');
              }
            }

            if (!"epp.package.standard".equals(product.getName()))
            {
              String packageName = element.getAttribute("packageName");
              if (packageName != null)
              {
                // If we are generating for a site that does not yet exist and we are on the master branch.
                if (eppSiteURI != null && "master".equals(branch))
                {
                  // Compute the site URL from the package name.
                  URI siteURI = URI
                      .createURI(eppSiteURI + "/" + packageName.replaceAll("[\\W&&[^ ]]", "").replace(" for ", " ").replaceAll(" +", "-").toLowerCase());
                  String key = getKey(packageName);
                  synchronized (sites)
                  {
                    for (int j = fakeNextRelease && trainIndex == trains.length - 1 ? trainIndex - 1 : trainIndex; j < trains.length; ++j)
                    {
                      String train = trains[j];
                      Map<URI, Map<String, URI>> releaseLocations = sites.get(train);
                      if (releaseLocations == null)
                      {
                        // Nothing yet for this train, so create it.
                        releaseLocations = new LinkedHashMap<>();
                        sites.put(train, releaseLocations);
                      }

                      Map<String, URI> map = releaseLocations.get(eppSiteURI);
                      if (map == null)
                      {
                        // Clear any existing map and create a new one for this EPP site.
                        releaseLocations.clear();
                        map = new LinkedHashMap<>();
                        releaseLocations.put(eppSiteURI, map);
                        map.put(key, siteURI);
                      }

                      // Replace the site for this key.
                      map.put(key, siteURI);
                    }
                  }
                }

                setProductLabel(product, packageName);
              }
            }

            XMLUtil.handleChildElements(element, new XMLUtil.ElementHandler()
            {
              @Override
              public void handleElement(Element childElement) throws Exception
              {
                String localName = childElement.getLocalName();
                if ("description".equals(localName))
                {
                  String description = childElement.getTextContent();
                  if (description != null)
                  {
                    product.setDescription(description.trim());
                  }
                }
              }
            });
          }
        });

        return;
      }
      catch (FileNotFoundException ex)
      {
        log.append(ex.getMessage()).append(" (FAILED)\n");
      }
      catch (Exception ex)
      {
        if (ex.getMessage().contains("File not found"))
        {
          log.append(ex.getMessage()).append(" (FAILED)\n");
        }
        else
        {
          ex.printStackTrace();
          System.err.println("url=" + url);
        }
      }
      finally
      {
        IOUtil.closeSilent(in);
      }
    }

    if (staticIconURL != null)
    {
      log.append(staticIconURL).append('\n');
    }
  }

  private void addImageURI(Product product, String imageURI)
  {
    if (ICON_DEFAULT.equals(imageURI))
    {
      return;
    }

    EMap<String, String> brandingInfos = getBrandingInfos(product);
    if (!brandingInfos.containsKey(AnnotationConstants.KEY_IMAGE_URI))
    {
      brandingInfos.put(AnnotationConstants.KEY_IMAGE_URI, imageURI.replaceAll("^http:", "https:"));
    }
  }

  private EMap<String, String> getBrandingInfos(Scope scope)
  {
    Annotation annotation = scope.getAnnotation(AnnotationConstants.ANNOTATION_BRANDING_INFO);
    if (annotation == null)
    {
      annotation = BaseFactory.eINSTANCE.createAnnotation(AnnotationConstants.ANNOTATION_BRANDING_INFO);
      scope.getAnnotations().add(annotation);
    }

    return annotation.getDetails();
  }

  private void getPackageBrandingSites()
  {
    Pattern pattern = Pattern.compile("<li class=\"[0-9][^>]+><a href=\"([^\"]+)\"[^>]*>([\\w]+) Packages</a></li>");
    PackageLocationLoader packageLocationLoader = new PackageLocationLoader(this);
    Set<URI> locations = new LinkedHashSet<>();
    for (String train : getTrains())
    {
      InputStream packages = null;
      InputStream alternativePackages = null;
      try
      {
        if (!train.equals(getMostRecentTrain()) && !"staging".equals(train))
        {
          try
          {
            URI siteURI = PACKAGES_URI.trimSegments(1).appendSegment(train).appendSegment("r");
            URL packagesURL = new URL(siteURI.toString());
            alternativePackages = packagesURL.openStream();

            System.out.println(train + " -> " + siteURI);
            Map<URI, Map<String, URI>> releaseLocations = new LinkedHashMap<>();
            Map<String, URI> packageLocations = new LinkedHashMap<>();
            releaseLocations.put(siteURI, packageLocations);
            sites.put(train, releaseLocations);
            locations.add(siteURI);
            continue;
          }
          catch (Exception ex)
          {
            //$FALL-THROUGH$
          }
        }

        URI packagesURI = PACKAGES_URI.trimSegments(1).appendSegment(getCorrespondingTrain(train)).appendSegment("");
        URL packagesURL = new URL(packagesURI.toString());
        packages = packagesURL.openStream();
        List<String> lines = IOUtil.readLines(packages, "UTF-8");
        for (String line : lines)
        {
          Matcher matcher = pattern.matcher(line);
          if (matcher.find())
          {
            URI siteURI = URI.createURI(matcher.group(1)).resolve(PACKAGES_URI);
            System.out.println(train + " -> " + siteURI);
            Map<URI, Map<String, URI>> releaseLocations = new LinkedHashMap<>();
            Map<String, URI> packageLocations = new LinkedHashMap<>();
            releaseLocations.put(siteURI, packageLocations);
            sites.put(train, releaseLocations);
            locations.add(siteURI);
            break;
          }
        }
      }
      catch (Exception ex)
      {
        if (train.equals(getMostRecentTrain()))
        {
          // System.out.println(train + " => " + getMostRecentReleasedTrain());
          // sites.put(train, sites.get(getMostRecentReleasedTrain()));
          ex.printStackTrace();
        }
        else
        {
          ex.printStackTrace();
        }
      }
      finally
      {
        IOUtil.closeSilent(packages);
        IOUtil.closeSilent(alternativePackages);
      }
    }

    getPlatformPackageBrandingSites(URI.createURI("https://download.eclipse.org/justj/?file=eclipse/downloads/drops4/"));
    getPlatformPackageBrandingSites(URI.createURI("https://archive.eclipse.org/justj/?file=eclipse/downloads/drops4/"));

    packageLocationLoader.perform(locations);
  }

  private boolean isIncubating(URI siteURI)
  {
    return Pattern.compile("incubat", Pattern.CASE_INSENSITIVE).matcher(siteURI.toString()).find();
  }

  private void getGeneralPackageBrandingSites(URI releasePackages)
  {
    InputStream inputStream = null;
    try
    {
      URL releasePackagesURL = new URL(releasePackages.toString());
      inputStream = releasePackagesURL.openStream();
      List<String> lines = IOUtil.readLines(inputStream, "UTF-8");
      Pattern pattern = Pattern.compile("^\\s+<a href=\"([^\"]+)\" title=[^>]*>([^<]+)</a>\\s*$");
      // <a href="/downloads/packages/release/oxygen/3a/eclipse-ide-eclipse-committers" title="Eclipse IDE for Eclipse Committers">Eclipse IDE for Eclipse
      // Committers</a>
      for (String line : lines)
      {
        Matcher matcher = pattern.matcher(line);
        if (matcher.find())
        {
          String packageName = matcher.group(2);
          String key = getKey(packageName);
          URI packageURI = URI.createURI(matcher.group(1));
          if (packageURI.isRelative())
          {
            packageURI = packageURI.resolve(releasePackages);
          }

          synchronized (sites)
          {
            LOOP: for (Entry<String, Map<URI, Map<String, URI>>> releaseEntry : sites.entrySet())
            {
              for (Map.Entry<URI, Map<String, URI>> productEntry : releaseEntry.getValue().entrySet())
              {
                if (releasePackages.equals(productEntry.getKey()))
                {
                  System.out.println(releaseEntry.getKey() + " -> " + packageName + " -> " + packageURI);
                  URI oldURI = productEntry.getValue().put(key, packageURI);
                  if (oldURI != null)
                  {
                    System.err.println("Conflicting key");
                  }
                  break LOOP;
                }
              }
            }
          }
        }
      }
    }
    catch (Exception ex)
    {
      ex.printStackTrace();
    }
    finally
    {
      IOUtil.closeSilent(inputStream);
    }
  }

  private void getPlatformPackageBrandingSites(URI releasePackages)
  {
    InputStream inputStream = null;
    try
    {
      inputStream = uriConverter.createInputStream(releasePackages);
      List<String> lines = IOUtil.readLines(inputStream, "UTF-8");
      Collections.reverse(lines);
      Pattern pattern = Pattern.compile("<a href=\"//(download|archive).eclipse.org/justj/\\?file=eclipse/downloads/drops4/([RS]-(4[.][0-9][0-9]?)[^\"]+)\">");
      for (String line : lines)
      {
        Matcher matcher = pattern.matcher(line);
        if (matcher.find())
        {
          URI packageURI = URI.createURI("https://" + matcher.group(1) + ".eclipse.org/eclipse/downloads/drops4/" + matcher.group(2) + "/");

          // Compute the train from the version number.
          String packageVersion = matcher.group(3);
          int minorVersionIndex = packageVersion.indexOf('.', 3);
          int version = Integer.parseInt(minorVersionIndex == -1 ? packageVersion.substring(2) : packageVersion.substring(2, minorVersionIndex));
          List<String> trains = Arrays.asList(getTrains());
          int index = trains.indexOf("neon") - (6 - version);
          if (index >= 0 && index < trains.size())
          {
            String train = trains.get(index);

            synchronized (sites)
            {
              Map<URI, Map<String, URI>> releaseLocations = sites.get(train);
              if (releaseLocations != null)
              {
                for (Map<String, URI> packageLocations : releaseLocations.values())
                {
                  if (!packageLocations.containsKey("Platform"))
                  {
                    System.out.println(train + " -> " + packageVersion + " -> " + packageURI);
                    packageLocations.put("Platform", packageURI);
                    packageLocations.put("SDK", packageURI);
                  }

                  break;
                }
              }
            }
          }
        }
      }
    }
    catch (Exception ex)
    {
      ex.printStackTrace();
    }
    finally
    {
      IOUtil.closeSilent(inputStream);
    }
  }

  private Set<String> getRootInstallIUs(IInstallableUnit productIU)
  {
    Set<String> rootInstallIUs = new TreeSet<>();
    for (IRequirement requirement : productIU.getRequirements())
    {
      if (requirement instanceof IRequiredCapability)
      {
        IRequiredCapability capability = (IRequiredCapability)requirement;
        IMatchExpression<IInstallableUnit> filter = capability.getFilter();
        if (filter != null)
        {
          String value = RequirementImpl.formatMatchExpression(filter);
          if (isInstallRootFilter(value))
          {
            String name = capability.getName();
            if (!name.startsWith("org.eclipse.justj.") && !name.equals("org.eclipse.oomph.setup.feature.group")
                && !"org.eclipse.platform.feature.group".contains(name))
            {
              rootInstallIUs.add(name);
            }
          }
        }
      }
    }

    return rootInstallIUs;
  }

  private Macro getJREs() throws ProvisionException, URISyntaxException, SAXException, IOException, ParserConfigurationException
  {
    // The p2 task for each JRE version will be stored in a macro.
    Macro jreMacro = SetupFactory.eINSTANCE.createMacro();
    jreMacro.setName("jre");
    jreMacro.setLabel("JRE");
    jreMacro.setDescription("The JRE macro provides tasks for installing JREs from JustJ's p2 update sites");

    // Load the JustJ update sites and look for all the IUs that represent the full JRE.
    IMetadataRepositoryManager manager = getMetadataRepositoryManager();
    IMetadataRepository jreRepository = manager.loadRepository(new java.net.URI(JUSTJ_JRES), null);
    IQueryResult<IInstallableUnit> features = jreRepository.query(QueryUtil.createIUGroupQuery(), null);
    Set<IInstallableUnit> ius = new TreeSet<>(Collections.reverseOrder());
    for (IInstallableUnit iu : features)
    {
      if (iu.getId().endsWith(".full.feature.group"))
      {
        ius.add(iu);
      }
    }

    // Boil them down by versions, excluding minor versions.
    // Because they are sorted this will grab the version with the largest micro version.
    Map<Version, IInstallableUnit> jreVersions = new TreeMap<>();
    for (IInstallableUnit iu : ius)
    {
      Version version = iu.getVersion();
      if (version instanceof OSGiVersion)
      {
        OSGiVersion osgiVersion = (OSGiVersion)version;
        int major = osgiVersion.getMajor();
        if (!EXCLUDED_NON_LTS_JUSTJ_VERSIONS.contains(major))
        {
          Version jreVersion = Version.createOSGi(major, osgiVersion.getMinor(), 0);
          if (!jreVersions.containsKey(jreVersion))
          {
            jreVersions.put(jreVersion, iu);
          }
        }
      }
    }

    for (IInstallableUnit iu : jreVersions.values())
    {
      IMetadataRepository childRepository = findRepository(jreRepository, iu);
      String model = iu.getProperty("org.eclipse.justj.model");
      Document document = XMLUtil.createDocumentBuilder().parse(new InputSource(new StringReader(model)));
      NodeList details = document.getElementsByTagNameNS("", "detail");
      String javaRuntimeVersion = null;
      for (int i = 0; i < details.getLength(); ++i)
      {
        Element element = (Element)details.item(i);
        if ("java.version".equals(element.getAttribute("key")))
        {
          javaRuntimeVersion = element.getElementsByTagNameNS("", "value").item(0).getTextContent();
          break;
        }
      }

      System.out.println("jre=" + iu + " -> " + childRepository.getLocation());

      Requirement jreRequirement = P2Factory.eINSTANCE.createRequirement(iu.getId());
      Set<String> filterValues = new TreeSet<>();
      for (IRequirement requirement : iu.getRequirements())
      {
        if (requirement instanceof IRequiredCapability)
        {
          IRequiredCapability capability = (IRequiredCapability)requirement;
          IMatchExpression<IInstallableUnit> filter = capability.getFilter();
          if (filter != null)
          {
            String value = RequirementImpl.formatMatchExpression(filter);
            Matcher matcher = ARCH_OS_FILTER_PATTERN.matcher(value);
            if (matcher.matches())
            {
              filterValues.add(value);
            }
          }
        }
      }

      if (!filterValues.isEmpty())
      {
        StringBuilder compositeFilter = new StringBuilder("(|");
        for (String value : filterValues)
        {
          compositeFilter.append(value);
        }

        jreRequirement.setFilter(compositeFilter.append(')').toString());
      }

      URI childRepositoryURI = URI.createURI(childRepository.getLocation().toString());
      childRepositoryURI = childRepositoryURI.trimSegments(1).appendSegment("latest");

      Repository jreChildRepository = P2Factory.eINSTANCE.createRepository(childRepositoryURI.toString());
      jreChildRepository.getAnnotations().add(BaseFactory.eINSTANCE.createAnnotation(Repository.ANNOTATION_REPOSITORY_REMEMBER));

      P2Task p2Task = SetupP2Factory.eINSTANCE.createP2Task();
      p2Task.getRequirements().add(jreRequirement);
      p2Task.getRepositories().add(jreChildRepository);

      // Get the version without the qualifier.
      OSGiVersion osgiVersion = (OSGiVersion)iu.getVersion();
      Version jreVersion = Version.createOSGi(osgiVersion.getMajor(), osgiVersion.getMinor(), osgiVersion.getMicro());
      p2Task.setLabel("JRE " + (javaRuntimeVersion != null ? javaRuntimeVersion : jreVersion));
      String description = iu.getProperty(IInstallableUnit.PROP_DESCRIPTION, null);
      p2Task.setDescription(description);

      if (osgiVersion.getMajor() >= 25)
      {
        Annotation jreSpecificTasks = BaseFactory.eINSTANCE.createAnnotation(AnnotationConstants.ANNOTATION_JRE_SPECIFIC_TASKS);
        EclipseIniTask addOpensJavaLangTask = SetupFactory.eINSTANCE.createEclipseIniTask();
        addOpensJavaLangTask.setOption("--add-opens=java.base/java.lang=ALL-UNNAMED");
        addOpensJavaLangTask.setVm(true);
        jreSpecificTasks.getContents().add(addOpensJavaLangTask);

        EclipseIniTask allowSecurityManagerTask = SetupFactory.eINSTANCE.createEclipseIniTask();
        allowSecurityManagerTask.setOption("-Djava.security.manager");
        allowSecurityManagerTask.setValue("=disallow");
        allowSecurityManagerTask.setVm(true);
        jreSpecificTasks.getContents().add(allowSecurityManagerTask);

        p2Task.getAnnotations().add(jreSpecificTasks);
      }
      else if (osgiVersion.getMajor() >= 18)
      {
        Annotation jreSpecificTasks = BaseFactory.eINSTANCE.createAnnotation(AnnotationConstants.ANNOTATION_JRE_SPECIFIC_TASKS);
        EclipseIniTask addOpensJavaLangTask = SetupFactory.eINSTANCE.createEclipseIniTask();
        addOpensJavaLangTask.setOption("--add-opens=java.base/java.lang=ALL-UNNAMED");
        addOpensJavaLangTask.setVm(true);
        jreSpecificTasks.getContents().add(addOpensJavaLangTask);

        EclipseIniTask allowSecurityManagerTask = SetupFactory.eINSTANCE.createEclipseIniTask();
        allowSecurityManagerTask.setOption("-Djava.security.manager");
        allowSecurityManagerTask.setValue("=allow");
        allowSecurityManagerTask.setVm(true);
        jreSpecificTasks.getContents().add(allowSecurityManagerTask);

        p2Task.getAnnotations().add(jreSpecificTasks);
      }
      else if (osgiVersion.getMajor() >= 17)
      {
        Annotation jreSpecificTasks = BaseFactory.eINSTANCE.createAnnotation(AnnotationConstants.ANNOTATION_JRE_SPECIFIC_TASKS);
        EclipseIniTask addOpensJavaLangTask = SetupFactory.eINSTANCE.createEclipseIniTask();
        addOpensJavaLangTask.setOption("--add-opens=java.base/java.lang=ALL-UNNAMED");
        addOpensJavaLangTask.setVm(true);
        jreSpecificTasks.getContents().add(addOpensJavaLangTask);
        p2Task.getAnnotations().add(jreSpecificTasks);
      }
      else if (osgiVersion.getMajor() >= 16)
      {
        Annotation jreSpecificTasks = BaseFactory.eINSTANCE.createAnnotation(AnnotationConstants.ANNOTATION_JRE_SPECIFIC_TASKS);
        EclipseIniTask illegalAccessTask = SetupFactory.eINSTANCE.createEclipseIniTask();
        illegalAccessTask.setOption("--illegal-access");
        illegalAccessTask.setValue("=permit");
        illegalAccessTask.setVm(true);
        jreSpecificTasks.getContents().add(illegalAccessTask);
        p2Task.getAnnotations().add(jreSpecificTasks);
      }

      jreMacro.getSetupTasks().add(p2Task);
    }

    return jreMacro;
  }

  private IMetadataRepository findRepository(IMetadataRepository repository, IInstallableUnit iu) throws URISyntaxException, ProvisionException
  {
    if (repository instanceof ICompositeRepository<?>)
    {
      ICompositeRepository<?> compositeRepository = (ICompositeRepository<?>)repository;
      for (java.net.URI childURI : compositeRepository.getChildren())
      {
        childURI = new java.net.URI(trimEmptyTrailingSegment(URI.createURI(childURI.toString())).toString());
        IMetadataRepository childRepository = manager.loadRepository(childURI, null);
        if (!childRepository.query(QueryUtil.createIUQuery(iu.getId(), iu.getVersion()), null).isEmpty())
        {
          return findRepository(childRepository, iu);
        }
      }

      throw new IllegalStateException("The iu " + iu + " is not found");
    }

    return repository;
  }

  private boolean isInstallRootFilter(String filter)
  {
    return filter != null && INSTALL_ROOTS_FILTER_PATTERN.matcher(filter).matches();
  }

  /**
   * @author Eike Stepper
   */
  private static final class TrainAndVersion
  {
    private final String train;

    private final Version version;

    private final Map<String, Set<IInstallableUnit>> ius;

    private final URI trainURI;

    private URI eppURI;

    public TrainAndVersion(String train, Version version, URI trainURI, URI eppURI, Map<String, Set<IInstallableUnit>> ius)
    {
      this.train = train;
      this.version = version;
      this.trainURI = trainURI;
      this.eppURI = eppURI;
      this.ius = ius;
    }

    public String getTrain()
    {
      return train;
    }

    public Version getVersion()
    {
      return version;
    }

    public URI getTrainURI()
    {
      return trainURI;
    }

    public URI getEPPURI()
    {
      return eppURI;

    }

    public Map<String, Set<IInstallableUnit>> getIUs()
    {
      return ius;
    }

    @Override
    public String toString()
    {
      return "" + train + "->" + version;
    }
  }

  /**
   * @author Ed Merks
   */
  public static class PackageLocationLoader extends WorkerPool<PackageLocationLoader, URI, PackageLocationLoader.LoadJob>
  {
    private ProductCatalogGenerator generator;

    public PackageLocationLoader(ProductCatalogGenerator generator)
    {
      this.generator = generator;
    }

    /**
     * @author Ed Merks
     */
    public class LoadJob extends WorkerPool.Worker<URI, PackageLocationLoader>
    {
      private LoadJob(PackageLocationLoader loader, URI uri, int id, boolean secondary)
      {
        super("Load " + uri, loader, uri, id, secondary);
      }

      @Override
      protected IStatus perform(IProgressMonitor monitor)
      {
        generator.getGeneralPackageBrandingSites(getKey());
        return Status.OK_STATUS;
      }
    }

    @Override
    protected LoadJob createWorker(URI key, int workerID, boolean secondary)
    {
      return new LoadJob(this, key, workerID, secondary);
    }
  }

  /**
   * @author Ed Merks
   */
  public static class RepositoryLoader extends WorkerPool<RepositoryLoader, String, RepositoryLoader.LoadJob>
  {
    private ProductCatalogGenerator generator;

    public RepositoryLoader(ProductCatalogGenerator generator)
    {
      this.generator = generator;
    }

    /**
     * @author Ed Merks
     */
    public class LoadJob extends WorkerPool.Worker<String, RepositoryLoader>
    {
      private LoadJob(RepositoryLoader loader, String train, int id, boolean secondary)
      {
        super("Load " + train, loader, train, id, secondary);
      }

      @Override
      protected IStatus perform(IProgressMonitor monitor)
      {
        try
        {
          generator.generate(getKey());
        }
        catch (Exception ex)
        {
          ex.printStackTrace();
        }

        return Status.OK_STATUS;
      }
    }

    @Override
    protected LoadJob createWorker(String key, int workerID, boolean secondary)
    {
      return new LoadJob(this, key, workerID, secondary);
    }
  }

  /**
   * @author Ed Merks
   */
  public static class ProductGenerator extends WorkerPool<ProductGenerator, String, ProductGenerator.GenerateJob>
  {
    private ProductCatalogGenerator generator;

    public ProductGenerator(ProductCatalogGenerator generator)
    {
      this.generator = generator;
    }

    /**
     * @author Ed Merks
     */
    public class GenerateJob extends WorkerPool.Worker<String, ProductGenerator>
    {
      private GenerateJob(ProductGenerator loader, String productID, int id, boolean secondary)
      {
        super("Load " + productID, loader, productID, id, secondary);
      }

      @Override
      protected IStatus perform(IProgressMonitor monitor)
      {
        try
        {
          generator.generateProduct(getKey());
        }
        catch (Exception ex)
        {
          ex.printStackTrace();
        }

        return Status.OK_STATUS;
      }
    }

    @Override
    protected GenerateJob createWorker(String key, int workerID, boolean secondary)
    {
      return new GenerateJob(this, key, workerID, secondary);
    }
  }

  private static class ProjectCatalogUpdater
  {
    private static final Pattern SDK_VERSION_PATTERN = Pattern.compile(".*/updates/(?<version>[0-9.]+)[-/].*");

    private static final Pattern SIMREL_VERSION_PATTERN = Pattern.compile(".*/releases/(?<version>[0-9-]+)/.*");

    private final ResourceSet resourceSet;

    private final URI output;

    private final URI simrel;

    private final URI sdk;

    private final String simrelVersion;

    private final String nextSimrelVersion;

    private final String sdkVersion;

    private final String nextSDKVersion;

    public ProjectCatalogUpdater(List<String> arguments, ResourceSet resourceSet)
    {
      this.resourceSet = resourceSet;
      output = URI.createURI(getArgument(arguments, "-output"));
      simrel = URI.createURI(getArgument(arguments, "-simrel"));
      sdk = URI.createURI(getArgument(arguments, "-sdk"));

      sdkVersion = getVersion(SDK_VERSION_PATTERN, sdk.toString());
      nextSDKVersion = getNextSDKVersion(sdkVersion);

      simrelVersion = getVersion(SIMREL_VERSION_PATTERN, simrel.toString());
      nextSimrelVersion = getNextSimrelVersion(simrelVersion);
    }

    private String getNextSDKVersion(String version)
    {
      Matcher matcher = Pattern.compile("(?<major>\\d+)\\.(?<minor>\\d+)").matcher(version);
      matcher.matches();
      String major = matcher.group("major");
      String minor = matcher.group("minor");
      return major + "." + (Integer.parseInt(minor) + 1);
    }

    private String getNextSimrelVersion(String version)
    {
      Matcher matcher = Pattern.compile("(?<year>\\d+)-(?<quarter>\\d+)").matcher(version);
      matcher.matches();
      String year = matcher.group("year");
      String quarter = matcher.group("quarter");
      switch (quarter)
      {
        case "03":
        {
          return year + "-" + "06";
        }
        case "06":
        {
          return year + "-" + "09";
        }
        case "09":
        {
          return year + "-" + "12";
        }
        default:
        case "12":
        {
          return Integer.parseInt(year) + 1 + "-" + "03";
        }
      }
    }

    private String getVersion(Pattern pattern, String value)
    {
      Matcher matcher = pattern.matcher(value);
      matcher.matches();
      return matcher.group("version");
    }

    public Object update() throws IOException
    {
      {
        Resource oomph = resourceSet.getResource(output.appendSegment("Oomph.setup"), true);
        EcoreUtil.resolveAll(resourceSet);
        List<EObject> objects = getAllObjects(oomph);
        for (EObject eObject : objects)
        {
          if (eObject instanceof RepositoryList)
          {
            RepositoryList repositoryList = (RepositoryList)eObject;
            EObject eContainer = repositoryList.eContainer();
            @SuppressWarnings("unchecked")
            List<EObject> containingList = (List<EObject>)eContainer.eGet(repositoryList.eContainmentFeature());
            int index = containingList.indexOf(repositoryList);
            if (index == 0)
            {
              String name = repositoryList.getName();
              if (simrelVersion.equals(name))
              {
                RepositoryList copy = EcoreUtil.copy(repositoryList);
                copy.setName(nextSimrelVersion);
                containingList.add(0, copy);
                break;
              }
            }
          }
        }
        oomph.save(Map.of());
      }

      {
        Resource gitHubProjects = resourceSet.getResource(output.appendSegment("com.github.projects.setup"), true);
        List<EObject> objects = getAllObjects(gitHubProjects);
        for (EObject eObject : objects)
        {
          if (eObject instanceof VariableTask)
          {
            VariableTask variable = (VariableTask)eObject;
            if ("eclipse.target.platform".equals(variable.getName()))
            {
              VariableChoice variableChoice = SetupFactory.eINSTANCE.createVariableChoice();
              variableChoice.setValue(nextSimrelVersion);
              variableChoice.setLabel("Eclipse " + nextSimrelVersion + " - " + nextSDKVersion);
              variable.getChoices().add(0, variableChoice);
            }
          }
        }
        gitHubProjects.save(Map.of());
      }

      {
        Resource eclipseProjects = resourceSet.getResource(output.appendSegment("org.eclipse.projects.setup"), true);
        List<EObject> objects = getAllObjects(eclipseProjects);
        for (EObject eObject : objects)
        {
          if (eObject instanceof VariableTask)
          {
            VariableTask variable = (VariableTask)eObject;
            if ("eclipse.latest.p2".equals(variable.getName()))
            {
              variable.setValue("https://download.eclipse.org/eclipse/updates/" + nextSDKVersion + "-I-builds");
              variable.setLabel("Eclipse Latest I-Build p2 Repository - " + nextSDKVersion);

              VariableTask releaseSDKVariable = SetupFactory.eINSTANCE.createVariableTask();
              releaseSDKVariable.setName("eclipse." + sdkVersion + ".release.p2");
              releaseSDKVariable.setLabel("Eclipse " + sdkVersion + " Release p2 Repository");
              releaseSDKVariable.setValue(sdk.toString());

              @SuppressWarnings("unchecked")
              List<EObject> containingList = (List<EObject>)variable.eContainer().eGet(variable.eContainmentFeature());
              containingList.add(containingList.indexOf(variable) + 1, releaseSDKVariable);
            }
            else if ("eclipse.latest.release.p2".equals(variable.getName()))
            {
              variable.setValue("${eclipse." + sdkVersion + ".release.p2}");
              variable.setLabel("Eclipse Latest Release p2 Repository - " + sdkVersion);
            }
            else if ("eclipse.target.platform".equals(variable.getName()))
            {
              VariableChoice variableChoice = SetupFactory.eINSTANCE.createVariableChoice();
              variableChoice.setValue(nextSimrelVersion);
              variableChoice.setLabel("Eclipse " + nextSimrelVersion + " - " + nextSDKVersion);
              variable.getChoices().add(0, variableChoice);
            }
            else if ("eclipse.target.platform.latest".equals(variable.getName()))
            {
              variable.setValue(nextSimrelVersion);
            }
            else if ("eclipse.target.platform.latest.released".equals(variable.getName()))
            {
              variable.setValue(simrelVersion);
            }
            else if ("eclipse.api.baseline.target.platform".equals(variable.getName()))
            {
              VariableChoice variableChoice = SetupFactory.eINSTANCE.createVariableChoice();
              variableChoice.setValue(simrelVersion);
              variableChoice.setLabel("Eclipse " + simrelVersion + " - " + sdkVersion);
              variable.getChoices().add(0, variableChoice);
            }
            else if ("eclipse.api.baseline.target.platform.latest.released".equals(variable.getName()))
            {
              variable.setValue(simrelVersion);
            }
          }
          else if (eObject instanceof RepositoryList)
          {
            RepositoryList repositoryList = (RepositoryList)eObject;
            EObject eContainer = repositoryList.eContainer();
            @SuppressWarnings("unchecked")
            List<EObject> containingList = (List<EObject>)eContainer.eGet(repositoryList.eContainmentFeature());
            int index = containingList.indexOf(repositoryList);
            if (index == 1)
            {
              RepositoryList releaseRepositoryList = P2Factory.eINSTANCE.createRepositoryList();
              releaseRepositoryList.setName(simrelVersion);
              releaseRepositoryList.getRepositories().add(P2Factory.eINSTANCE.createRepository("${eclipse." + sdkVersion + ".release.p2}"));

              String name = repositoryList.getName();
              if (simrelVersion.equals(name))
              {
                // Modular Target
                repositoryList.setName(nextSimrelVersion);
                containingList.add(index + 1, releaseRepositoryList);
              }
              else
              {
                // Modular API Baseline Target
                containingList.add(index, releaseRepositoryList);
              }
            }
          }
        }
        eclipseProjects.save(Map.of());
      }

      return null;
    }
  }

  private static class IndexNotificationUpdater
  {
    private final ResourceSet resourceSet;

    private final URI output;

    private final String milestoneVersion;

    private IMetadataRepository releaseRepository;

    private final URI releaseURI;

    private final URI milestoneURI;

    private IMetadataRepository milestoneRepository;

    public IndexNotificationUpdater(List<String> arguments, ResourceSet resourceSet, IMetadataRepositoryManager manager) throws Exception
    {
      this.resourceSet = resourceSet;
      output = URI.createURI(getArgument(arguments, "-output"));
      releaseURI = URI.createURI(getArgument(arguments, "-release"));
      releaseRepository = manager.loadRepository(java.net.URI.create(releaseURI.toString()), null);
      milestoneURI = URI.createURI(getArgument(arguments, "-milestone"));
      milestoneVersion = getArgument(arguments, "-milestoneVersion");
      milestoneRepository = manager.loadRepository(java.net.URI.create(milestoneURI.toString()), null);
    }

    public Object update() throws IOException
    {
      Resource indexResource = resourceSet.getResource(output.appendSegment(SetupContext.INDEX_SETUP_NAME), true);
      Index index = (Index)indexResource.getContents().get(0);
      for (Annotation annotation : index.getAnnotations())
      {
        String uri = annotation.getDetails().get(AnnotationConstants.KEY_URI);
        if ("https://www.eclipse.org/setups/notification/milestone".equals(uri))
        {
          for (EObject eObject : annotation.eContents())
          {
            if (eObject instanceof Requirement)
            {
              Requirement requirement = (Requirement)eObject;
              if ("org.eclipse.epp.package.common".equals(requirement.getName()))
              {
                requirement.setVersionRange(getVersionRange(milestoneRepository, "org.eclipse.epp.package.common"));
              }
            }
          }
        }
        else if ("https://www.eclipse.org/setups/notification/release/".equals(uri))
        {
          for (EObject eObject : annotation.eContents())
          {
            if (eObject instanceof Requirement)
            {
              Requirement requirement = (Requirement)eObject;
              if ("org.eclipse.epp.package.common".equals(requirement.getName()))
              {
                requirement.setVersionRange(getVersionRange(releaseRepository, "org.eclipse.epp.package.common"));
              }
            }
          }
        }
      }

      Resource milestoneConfigurationResource = resourceSet
          .getResource(URI.createURI("releng/org.eclipse.oomph.releng/www/notification/milestone/Milestone.setup").resolve(output), true);
      for (TreeIterator<EObject> it = milestoneConfigurationResource.getAllContents(); it.hasNext();)
      {
        EObject eObject = it.next();
        if (eObject instanceof Requirement)
        {
          Requirement requirement = (Requirement)eObject;
          if ("org.eclipse.epp.package.common".equals(requirement.getName()))
          {
            OSGiVersion version = getVersion(milestoneRepository, "org.eclipse.epp.package.common");
            requirement.setVersionRange(
                new VersionRange(Version.createOSGi(version.getMajor(), version.getMinor(), 0), true, Version.createOSGi(version.getMajor() + 1, 0, 0), false));
            break;
          }
        }
      }

      Path milestoneIndexPath = Path.of(URI.createURI("releng/org.eclipse.oomph.releng/www/notification/milestone/index.html").resolve(output).toFileString());
      String milestoneIndex = Files.readString(milestoneIndexPath) //
          .replaceFirst("(version = ')[^']+(')", "$1" + milestoneURI.lastSegment() + "$2")
          .replaceFirst("(milestone = ')[^']+(')", "$1" + milestoneVersion + "$2");

      Path releaseIndexPath = Path.of(URI.createURI("releng/org.eclipse.oomph.releng/www/notification/release/index.html").resolve(output).toFileString());
      String releaseIndex = Files.readString(releaseIndexPath) //
          .replaceFirst("(version = ')[^']+(')", "$1" + releaseURI.lastSegment() + "$2");

      Files.writeString(milestoneIndexPath, milestoneIndex);
      Files.writeString(releaseIndexPath, releaseIndex);
      indexResource.save(Map.of());
      milestoneConfigurationResource.save(Map.of());

      return null;
    }

    private OSGiVersion getVersion(IMetadataRepository repository, String id)
    {
      IQueryResult<IInstallableUnit> query = repository.query(QueryUtil.createIUQuery("org.eclipse.epp.package.common"), null);
      IInstallableUnit[] ius = query.toArray(IInstallableUnit.class);
      if (ius.length != 1)
      {
        throw new IllegalStateException("Expecting exactly one result: " + Arrays.asList(ius));
      }
      return (OSGiVersion)ius[0].getVersion();
    }

    private VersionRange getVersionRange(IMetadataRepository repository, String id)
    {
      OSGiVersion version = getVersion(repository, id);
      return new VersionRange(Version.createOSGi(version.getMajor(), version.getMinor() - 1, 0), true, version, false);
    }
  }

  private static List<EObject> getAllObjects(Resource resource)
  {
    List<EObject> result = new ArrayList<>();
    for (TreeIterator<EObject> it = EcoreUtil.getAllProperContents(resource, false); it.hasNext();)
    {
      result.add(it.next());
    }
    return result;
  }

  private static String getArgument(List<String> arguments, String name)
  {
    var index = arguments.indexOf(name);
    if (index >= 0)
    {
      arguments.remove(index);
      if (index < arguments.size())
      {
        return arguments.remove(index);
      }
    }

    return null;
  }

}
