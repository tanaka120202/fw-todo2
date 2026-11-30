package com.example.todoapp2;

import java.lang.annotation.*;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Auditable {
    Action value();

    enum Action { CREATE, UPDATE, DELETE, BULK_DELETE, BULK_STATUS }
}
