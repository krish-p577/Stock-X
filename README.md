# Stock-X
( currently in progress ! ) 

Build and track the portfolios of you and your friends. 

stack
- PostgreSQL
- Java
- TUI (tbd) 
- GCP VM 


## to run it

Check your terminal setup:

```text
java -version
javac -version
mvn -version
```

Start Docker Desktop before running Docker commands on Windows or macOS. Java runs on your computer and connects to PostgreSQL inside Docker; a separate local PostgreSQL installation is not needed.

For a new development database, run this once (the same command works in PowerShell, Bash, and Zsh):

```text
docker run --name cscc43-postgres -e POSTGRES_USER=postgres -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=mydb -p 127.0.0.1:5433:5432 -v cscc43-pgdata:/var/lib/postgresql -d postgres:19
```

Check that the server is ready:

```text
docker ps
docker logs cscc43-postgres
docker exec cscc43-postgres pg_isready -U postgres -d mydb
```


The starter still inserts into and queries `testtbl`. Creating `mydb` alone does not create this table. Run this once:



### to compile and run 

From the directory containing `pom.xml`, run:

```text
mvn compile
mvn exec:java "-Dexec.mainClass=cs.toronto.edu.Main"
```


to fill the database with the tables created from schema.sql run this in powershell
``` Get-Content -Raw .\schema\schema.sql | docker exec -i cscc43-postgres psql -U postgres -d mydb```




# Tasks
[] register and log in
[] each user has portfolios
    they can add stocks and stuff to it? 
[] each user has stock lists
    can manage in the same way they manage their portfolios
[] Analyize and predict the performance of stocks, portfolios and stocklists, based on historical performance
    a lot but should be chill icl
[] send friend requests, view and accept friend requests, view and remove existing friends
[] share stocklists with friends to **request reviews**
    probably have to update the database here to allow friends to share stocklists
[] make stock lists public and have publicly avaliable reviews
