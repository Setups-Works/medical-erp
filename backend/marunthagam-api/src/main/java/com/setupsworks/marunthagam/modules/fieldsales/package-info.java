/**
 * Field sales (MOB-02): the day of a wholesale salesman. Whose login is which salesman, visits, and the orders taken on
 * them, which are ordinary sales orders. Routes, the salesman master and customer set-up belong to sales.
 */
@org.springframework.modulith.ApplicationModule(id = "fieldsales", allowedDependencies = { "audit::api", "catalog::api",
        "identity::api", "party::api", "payment::api", "sales::api", "tenancy::api" })
package com.setupsworks.marunthagam.modules.fieldsales;
