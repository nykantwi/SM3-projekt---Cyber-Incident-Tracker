package app.config;

import app.controllers.ExceptionController;
import app.controllers.SecurityController;
import app.dao.IncidentDAO;
import app.dao.IncidentService;
import app.dao.UserDAO;
import app.exceptions.ApiException;
import app.routes.Routes;
import app.security.ISecurityDAO;
import io.javalin.Javalin;
import io.javalin.config.JavalinConfig;
import io.javalin.http.HandlerType;
import io.javalin.http.Handler;
import jakarta.persistence.EntityManagerFactory;
import lombok.NoArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;


@NoArgsConstructor(access = lombok.AccessLevel.PRIVATE)
public class ApplicationConfig {

    private static Routes routes;
    private static final Logger LOGGER = LoggerFactory.getLogger(ApplicationConfig.class);
    private static final ExceptionController exceptionController = new ExceptionController();

    public static void configuration(JavalinConfig config) {
        config.router.contextPath = "/api/v1"; // base path for all routes
        config.showJavalinBanner = false;
        config.http.defaultContentType = "application/json"; // default content type for requests
        config.router.apiBuilder(routes.getRoutes());

        // Plugins
        config.bundledPlugins.enableRouteOverview("/routes"); // enables route overview at /routes
        config.bundledPlugins.enableCors(cors -> cors.addRule(rule -> {
            rule.allowHost("http://localhost:5173", "https://cit.antwi.dk");
        }));
        config.bundledPlugins.enableHttpAllowedMethodsOnRoutes();
    }

    public static String getProperty(String propName) throws IOException
    {
        try (InputStream is = HibernateConfig.class.getClassLoader().getResourceAsStream("properties-from-pom.properties"))
        {
            Properties prop = new Properties();
            prop.load(is);
            return prop.getProperty(propName);
        } catch (IOException ex) {
            ex.printStackTrace();
            throw new IOException("Could not read property from pom file. Build Maven!");
        }
    }

    public static Javalin startServer(int port) {
        return startServer(port, HibernateConfig.getEntityManagerFactory());
    }

    public static Javalin startServer(int port, EntityManagerFactory emf) {
        IncidentDAO incidentDAO = new IncidentDAO(emf);
        UserDAO userDAO = new UserDAO(emf);

        IncidentService incidentService = new IncidentService(incidentDAO, userDAO);
        routes = new Routes(incidentService,userDAO);

        var app = Javalin.create(ApplicationConfig::configuration);

        SecurityController securityController = new SecurityController(userDAO);

        Handler authenticateIncident = ctx -> {
            // Browserens CORS-preflight sendes uden JWT.
            if (ctx.method() != HandlerType.OPTIONS) {
                securityController.authenticate(ctx);
            }
        };
        app.beforeMatched("/incidents", authenticateIncident);
        app.beforeMatched("/incidents/*", authenticateIncident);

        app.beforeMatched("/incidents/{id}", ctx -> {
            if (ctx.method() == HandlerType.DELETE) {
                securityController.authorizeAdmin(ctx);
            }
        });

        app.exception(ApiException.class, exceptionController::apiExceptionHandler);
        app.exception(Exception.class, exceptionController::exceptionHandler);
        app.start(port);
        return app;
    }

    public static void stopServer(Javalin app) {
        app.stop();
    }
}
