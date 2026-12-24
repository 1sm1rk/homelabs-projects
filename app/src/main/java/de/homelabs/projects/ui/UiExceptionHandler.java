package de.homelabs.projects.ui;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.ModelAndView;

import de.homelabs.projects.domain.ConflictException;
import de.homelabs.projects.domain.ForbiddenException;
import de.homelabs.projects.domain.NotFoundException;
import de.homelabs.projects.domain.ShortCodeConflictException;
import jakarta.servlet.http.HttpServletRequest;

/**
 * The views answer errors with HTML: a failed page read shows a state page, a failed write a
 * notice that htmx places inside the form that was sent.
 */
@ControllerAdvice(basePackageClasses = UiExceptionHandler.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class UiExceptionHandler {

    @ExceptionHandler(NotFoundException.class)
    ModelAndView notFound(NotFoundException exception, HttpServletRequest request) {
        return answer(request, HttpStatus.NOT_FOUND, "notFound", exception.getMessage());
    }

    @ExceptionHandler(ForbiddenException.class)
    ModelAndView forbidden(ForbiddenException exception, HttpServletRequest request) {
        return answer(request, HttpStatus.FORBIDDEN, "forbidden", exception.getMessage());
    }

    @ExceptionHandler(ShortCodeConflictException.class)
    ModelAndView shortCode(ShortCodeConflictException exception, HttpServletRequest request) {
        return answer(request, HttpStatus.CONFLICT, "invalid",
                exception.getMessage() + " — " + String.join(", ", exception.suggestions()));
    }

    @ExceptionHandler(ConflictException.class)
    ModelAndView conflict(ConflictException exception, HttpServletRequest request) {
        return answer(request, HttpStatus.CONFLICT, "invalid", exception.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ModelAndView invalid(IllegalArgumentException exception, HttpServletRequest request) {
        return answer(request, HttpStatus.UNPROCESSABLE_CONTENT, "invalid", exception.getMessage());
    }

    private static ModelAndView answer(HttpServletRequest request, HttpStatus status, String kind, String message) {
        boolean write = "POST".equals(request.getMethod());
        ModelAndView view = new ModelAndView(write ? "projects/error" : "projects/state");
        view.addObject("kind", kind);
        view.addObject("message", message);
        view.setStatus(status);
        return view;
    }
}
