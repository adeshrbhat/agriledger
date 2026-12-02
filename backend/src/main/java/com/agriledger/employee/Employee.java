package com.agriledger.employee;

import jakarta.persistence.*;

@Entity
@Table(name="employees")
public class Employee {
    @Id
    private Long id;

    @Column(name="farm_id", nullable=false)
    private Long farmId;

    protected Employee() {}
}
