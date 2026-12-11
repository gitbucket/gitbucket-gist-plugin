import gitbucket.core.controller.Context
import gitbucket.core.model._
import gitbucket.core.service.AccountService
import gitbucket.gist.service.{GistAccountHook, GistService}
import gitbucket.core.service.SystemSettingsService.SystemSettings
import gitbucket.gist.controller.GistController
import gitbucket.core.plugin._
import io.github.gitbucket.solidbase.migration.LiquibaseMigration
import io.github.gitbucket.solidbase.model.Version
import java.io.File
import javax.servlet.ServletContext
import gitbucket.gist.util.Configurations._

class Plugin extends gitbucket.core.plugin.Plugin {

  override val pluginId: String = "gist"

  override val pluginName: String = "Gist Plugin"

  override val description: String = "Provides Gist feature on GitBucket."

  override val versions: List[Version] = List(
    new Version("2.0.0", // This is mistake in 4.0.0 but it can't be fixed for migration.
      new LiquibaseMigration("update/gitbucket-gist_2.0.xml")
    ),
    new Version("4.2.0",
      new LiquibaseMigration("update/gitbucket-gist_4.2.xml")
    ),
    new Version("4.4.0"),
    new Version("4.5.0"),
    new Version("4.6.0"),
    new Version("4.7.0"),
    new Version("4.8.0"),
    new Version("4.9.0"),
    new Version("4.9.1"),
    new Version("4.10.0"),
    new Version("4.11.0"),
    new Version("4.12.0"),
    new Version("4.13.0"),
    new Version("4.14.0"),
    new Version("4.15.0"),
    new Version("4.16.0"),
    new Version("4.17.0"),
    new Version("4.18.0"),
    new Version("4.19.0"),
    new Version("4.20.0"),
    new Version("4.21.0"),
    new Version("4.22.0"),
    new Version("4.23.0"),
    new Version("4.24.0"),
    new Version("4.25.0"),
    new Version("4.26.0"),
    new Version("4.27.0",
      new LiquibaseMigration("update/gitbucket-gist_4.27.xml")
    )
  )

  override def initialize(registry: PluginRegistry, context: ServletContext, settings: SystemSettings): Unit = {
    super.initialize(registry, context, settings)

    // Create gist repository directory
    val rootdir = new File(GistRepoDir)
    if(!rootdir.exists){
      rootdir.mkdirs()
    }

  }

  override val repositoryRoutings: Seq[GitRepositoryRouting] = Seq(
    GitRepositoryRouting("gist/(.+?)/(.+?)\\.git", "gist/$1/$2", new GistRepositoryFilter())
  )

  override val accountHooks: Seq[AccountHook] = Seq(new GistAccountHook())

  override val controllers: Seq[(String, GistController)] = Seq(
    "/*" -> new GistController()
  )

  override val globalMenus: Seq[Context => Option[Link]] = Seq(
    (context: Context) => Some(Link("snippets", "Snippets", "gist"))
  )
  override val profileTabs: Seq[(Account, Context) => Option[Link]] = Seq(
    (account: Account, context: Context) => Some(Link("snippets", "Snippets", s"gist/${account.userName}/_profile"))
  )
  override val assetsMappings: Seq[(String, String)] = Seq("/gist" -> "/gitbucket/gist/assets")

//  override def javaScripts(registry: PluginRegistry, context: ServletContext, settings: SystemSettings): Seq[(String, String)] = {
//    // Add Snippet link to the header
//    val path = settings.baseUrl.getOrElse(context.getContextPath)
//    Seq(
//      ".*" -> s"""
//        |var accountName = $$('div.account-username').text();
//        |if(accountName != ''){
//        |  var active = location.href.endsWith('_profile');
//        |  $$('li:has(a:contains(Public Activity))').after(
//        |    $$('<li' + (active ? ' class="active"' : '') + '><a href="${path}/gist/' + accountName + '/_profile">Snippets</a></li>')
//        |  );
//        |}
//      """.stripMargin
//    )
//  }
}

class GistRepositoryFilter extends GitRepositoryFilter with AccountService with GistService {

  override def filter(path: String, userName: Option[String], settings: SystemSettings, isUpdating: Boolean)
                     (implicit session: Session): Boolean = {
    if(isUpdating){
      (for {
        userName <- userName
        account  <- getAccountByUserName(userName)
      } yield
        path.startsWith("/" + userName + "/") || account.isAdmin
      ).getOrElse(false)
    } else {
      // A private gist only for its owner (or the owner group's members) and admins
      "^/gist/([^/]+)/([^/]+?)\\.git(/|$)".r.findFirstMatchIn(path).flatMap(m => getGist(m.group(1), m.group(2))) match {
        case Some(gist) if gist.mode == "PRIVATE" =>
          userName.flatMap(getAccountByUserName(_)).exists { account =>
            account.isAdmin || account.userName == gist.userName ||
              getGroupsByUserName(account.userName).contains(gist.userName)
          }
        case _ => true
      }
    }
  }

}
