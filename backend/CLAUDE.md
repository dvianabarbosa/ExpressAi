# Project of Refactorization

We will refactor an MVP project under /Users/daniloviana/Applications/ai_assistents/lovebot  .. The project backend now will use Java + Maven and some spring boot features for dependency injection and security  and we will use NextJs (the same frontend we can find in  
 /Users/daniloviana/Applications/ai_assistents/lovebot

## Java Style Guide

Follow https://google.github.io/styleguide/javaguide.html for java style and ident. 

# Backend
## Phase 1
Read from the project (/Users/daniloviana/Applications/ai_assistents/lovebot) to undertand the project and how is it build now. We will use a clean architecture approach to make it scalable as much as possible
For clean and scalable architecture we will use layered architecured and directions from the pdf found in the root project directory (Clean Architecture A Craftsman Guide to Software Structure and Design.pdf)

Use TDD approach to create unit test and test the functionalites and then will implement to make the test pass (TDD approach) .

Core (publics API if needed and and business logic layer only ) will be create in  this first phase. 

##  Phase 2 (interface adapters: persistence + Spring Web controllers + external API clients)

- Create the presentation layer, build the endpoints (API) to be consumed later by the frontend . Keep following the clean architecture process 
