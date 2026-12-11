import gitbucket.core.GitBucketCoreModule
import gitbucket.core.plugin.{AccountHookV2, PluginRegistry}
import gitbucket.core.service.AccountService
import gitbucket.core.util.{DatabaseConfig, FileUtil}
import gitbucket.gist.model.{Gist, GistComment}
import gitbucket.gist.model.Profile._
import gitbucket.gist.model.Profile.profile.blockingApi._
import gitbucket.gist.util.Configurations.GistRepoDir
import io.github.gitbucket.solidbase.Solidbase
import io.github.gitbucket.solidbase.model.Module
import liquibase.database.core.H2Database
import liquibase.database.jvm.JdbcConnection
import org.apache.commons.io.FileUtils
import org.scalatest.funsuite.AnyFunSuite

import java.io.File
import java.nio.charset.StandardCharsets
import java.sql.DriverManager
import java.util.Date
import scala.util.{Random, Using}

class AccountRenameSpec extends AnyFunSuite {

  private val plugin = new Plugin()

  // Like GitBucket does when it loads the plugin
  plugin.accountHooks.foreach(PluginRegistry().addAccountHook)

  /** A new H2 database with GitBucket's tables and the plugin's tables up to (and including) `upTo`. */
  private def withTestDB[A](upTo: String = plugin.versions.last.getVersion)(action: Session => A): A =
    FileUtil.withTmpDir(new File(FileUtils.getTempDirectory, Random.alphanumeric.take(10).mkString)) { dir =>
      val (url, user, pass) = (DatabaseConfig.url(Some(dir.toString)), DatabaseConfig.user, DatabaseConfig.password)
      org.h2.Driver.load()
      Using.resource(DriverManager.getConnection(url, user, pass)) { conn =>
        val db = new H2Database()
        db.setConnection(new JdbcConnection(conn))
        val classLoader = Thread.currentThread.getContextClassLoader
        new Solidbase().migrate(conn, classLoader, db, GitBucketCoreModule)
        val versions = plugin.versions.takeWhile(_.getVersion != upTo) :+ plugin.versions.find(_.getVersion == upTo).get
        new Solidbase().migrate(conn, classLoader, db, new Module(plugin.pluginId, versions: _*))
      }
      Database.forURL(url, user, pass).withSession(action)
    }

  // Each test uses its own user names, as the gist directory (under the test GitBucket home) is shared
  private def uniqueName(prefix: String): String = s"$prefix-${Random.alphanumeric.take(8).mkString.toLowerCase}"

  private def createAccount(userName: String)(implicit s: Session): Unit =
    AccountService.createAccount(userName, userName, userName, s"$userName@example.com", false, None, None)

  private def gist(userName: String, repositoryName: String, origin: Option[(String, String)] = None): Gist = {
    val now = new Date()
    Gist(userName, repositoryName, "title", "description", now, now, origin.map(_._1), origin.map(_._2), "PUBLIC")
  }

  private def updateRule(constraintName: String)(implicit s: Session): String =
    Using.resource(
      s.conn.prepareStatement("SELECT UPDATE_RULE FROM INFORMATION_SCHEMA.REFERENTIAL_CONSTRAINTS WHERE CONSTRAINT_NAME = ?")
    ) { st =>
      st.setString(1, constraintName)
      Using.resource(st.executeQuery()) { rs => rs.next(); rs.getString(1) }
    }

  test("all account hooks of the plugin support renaming accounts") {
    assert(plugin.accountHooks.nonEmpty)
    assert(plugin.accountHooks.forall(_.isInstanceOf[AccountHookV2]))
  }

  test("the 4.27.0 migration lets GIST and GIST_COMMENT follow account renames") {
    val constraints = Seq("IDX_GIST_FK0", "IDX_GIST_COMMENT_FK0", "IDX_GIST_COMMENT_FK1")
    withTestDB("4.26.0") { implicit session =>
      constraints.foreach(c => assert(updateRule(c) != "CASCADE", c))
    }
    withTestDB() { implicit session =>
      constraints.foreach(c => assert(updateRule(c) == "CASCADE", c))
    }
  }

  test("without the 4.27.0 migration, renaming an account with gists fails") {
    withTestDB("4.26.0") { implicit session =>
      val alice = uniqueName("alice")
      createAccount(alice)
      Gists.insert(gist(alice, "gist1"))

      intercept[java.sql.SQLException] {
        AccountService.renameAccount(alice, s"$alice-2")
      }
    }
  }

  test("renaming an account keeps its gists, comments, forks and gist repositories") {
    withTestDB() { implicit session =>
      val alice = uniqueName("alice")
      val bob = uniqueName("bob")
      val alice2 = s"$alice-2"
      createAccount(alice)
      createAccount(bob)

      Gists.insertAll(
        gist(alice, "gist1"),
        gist(bob, "gist1", origin = Some((alice, "gist1"))), // bob forked alice's gist
        gist(alice, "gist2", origin = Some((bob, "gist2"))), // alice forked bob's gist
        gist(bob, "gist2")
      )
      val now = new Date()
      GistComments.insert(GistComment(alice, "gist1", commentedUserName = bob, content = "by bob", registeredDate = now, updatedDate = now))
      GistComments.insert(GistComment(bob, "gist2", commentedUserName = alice, content = "by alice", registeredDate = now, updatedDate = now))

      val file = new File(GistRepoDir, s"$alice/gist1/README.md")
      FileUtils.write(file, "hello", StandardCharsets.UTF_8)

      AccountService.renameAccount(alice, alice2)

      assert(
        Gists.list.map(g => (g.userName, g.repositoryName, g.originUserName, g.originRepositoryName)).toSet == Set(
          (alice2, "gist1", None, None),
          (bob, "gist1", Some(alice2), Some("gist1")),
          (alice2, "gist2", Some(bob), Some("gist2")),
          (bob, "gist2", None, None)
        )
      )
      assert(
        GistComments.list.map(c => (c.userName, c.repositoryName, c.commentedUserName, c.content)).toSet == Set(
          (alice2, "gist1", bob, "by bob"),
          (bob, "gist2", alice2, "by alice")
        )
      )
      assert(!new File(GistRepoDir, alice).exists)
      assert(FileUtils.readFileToString(new File(GistRepoDir, s"$alice2/gist1/README.md"), StandardCharsets.UTF_8) == "hello")
    }
  }

  test("renaming an account without gists works and creates no gist directory") {
    withTestDB() { implicit session =>
      val carol = uniqueName("carol")
      createAccount(carol)

      AccountService.renameAccount(carol, s"$carol-2")

      assert(!new File(GistRepoDir, carol).exists)
      assert(!new File(GistRepoDir, s"$carol-2").exists)
    }
  }
}
