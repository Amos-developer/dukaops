package com.dukaops.backend.contact;

import java.util.Map;
import com.dukaops.backend.sales.SalesCustomerController;
import com.dukaops.backend.sales.SalesController;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes={ContactController.class,SalesCustomerController.class,SalesController.class})
public class CustomerErrors {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String,String>> rejected(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message",error.getReason()==null?"This customer or sale action is unavailable.":error.getReason()));
    }
}
