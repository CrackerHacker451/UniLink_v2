package com.example.unilink.models

data class PersonalizedFeed(
    var recommendedProjects: List<Project> = emptyList(),
    var recommendedStudents: List<User> = emptyList(),
    var recommendedEvents: List<CampusEvent> = emptyList()
)
