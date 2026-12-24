package de.homelabs.projects.api;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import de.homelabs.projects.domain.CurrentUser;
import de.homelabs.projects.domain.ForbiddenException;

/** The subject of the token on the running request. */
@Component
class RequestCurrentUser implements CurrentUser {

    @Override
    public String sub() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
            return jwt.getSubject();
        }
        throw new ForbiddenException("no authenticated user");
    }
}
