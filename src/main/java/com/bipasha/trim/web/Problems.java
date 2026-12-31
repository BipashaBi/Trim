package com.bipasha.trim.web;

import com.bipasha.trim.domain.*;
import jakarta.servlet.http.*;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.ModelAndView;

@ControllerAdvice
public class Problems {
  @ExceptionHandler({
    Failure.class,
    MethodArgumentNotValidException.class,
    HttpMessageNotReadableException.class,
    MethodArgumentTypeMismatchException.class,
    MissingServletRequestParameterException.class,
    OptimisticLockingFailureException.class
  })
  Object handle(Exception ex, HttpServletRequest req, HttpServletResponse res) {
    Failure failure =
        ex instanceof Failure f
            ? f
            : ex instanceof OptimisticLockingFailureException
                ? new Failure(409, "The link changed. Reload and try again.")
                : Failure.invalid("Check your input and try again.");
    res.setStatus(failure.status);
    if (failure.retry > 0) res.setHeader("Retry-After", Integer.toString(failure.retry));
    if (req.getRequestURI().startsWith("/api/")) {
      var body =
          ProblemDetail.forStatusAndDetail(
              HttpStatus.valueOf(failure.status), failure.getMessage());
      return ResponseEntity.status(failure.status)
          .contentType(MediaType.APPLICATION_PROBLEM_JSON)
          .body(body);
    }
    ModelAndView page = new ModelAndView("error");
    page.addObject("status", failure.status);
    page.addObject("reason", failure.getMessage());
    return page;
  }
}
