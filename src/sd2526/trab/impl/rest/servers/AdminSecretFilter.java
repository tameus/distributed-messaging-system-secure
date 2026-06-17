package sd2526.trab.impl.rest.servers;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;
import sd2526.trab.impl.utils.SharedSecret;

@Provider
public class AdminSecretFilter implements ContainerRequestFilter {
    @Override
    public void filter(ContainerRequestContext ctx) {
        if (ctx.getUriInfo().getPath().contains("admin")) {
            String secret = ctx.getHeaderString(SharedSecret.HEADER);
            if (!SharedSecret.VALUE.equals(secret))
                ctx.abortWith(Response.status(Response.Status.FORBIDDEN).build());
        }
    }
}